#!/usr/bin/env python3
"""Pre-flight resource check for CI (tools/check_resources.py).

Runs after every patch step, before Gradle, so a missing resource
fails in seconds listing ALL of them instead of one per ~7-minute
CI run. Stdlib only.

For each Android app module (app, tv, wearos) collect every resource the
module itself provides (res files + values definitions + resValue), then
every reference in its res XML, AndroidManifests and Kotlin/Java R.* uses,
and report references with no provider. Library resources are the known
false-positive source: style parents with a dot (Theme.AppCompat...),
@android: refs and R classes imported from libraries are skipped, and a
small allowlist covers library drawables/attrs the app themes override or
reference. Compose-resources (sharedUi) Res.* references are checked too.

Exit 1 if anything is missing, listing ALL of them at once.
"""
import os, re, sys, pathlib, collections

ROOT = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
MODULES = ["app", "tv", "wearos"]
# Resources legitimately provided by dependencies (verified against the
# dependency list in app/build.gradle.kts): appcompat/material/media3/cast.
LIB_OK = {
    ("drawable", n) for n in [
        "media3_icon_next", "media3_icon_previous", "media3_icon_play",
        "media3_icon_pause", "media3_notification_small_icon",
    ]
}
REF_RE = re.compile(r"@\+?(drawable|mipmap|font|raw|layout|xml|color|string|style|dimen|bool|integer|attr|array|plurals|id|anim|animator|menu|navigation|transition|interpolator)/([A-Za-z0-9_.]+)")
ATTR_REF_RE = re.compile(r"\?attr/([A-Za-z0-9_]+)")
VALUES_DEF_RE = re.compile(r"<(string|color|style|dimen|bool|integer|attr|plurals|string-array|integer-array|array|item)\s+[^>]*name=\"([^\"]+)\"")
STYLE_PARENT_RE = re.compile(r"<style\s+[^>]*parent=\"([^\"]+)\"")
R_REF_RE = re.compile(r"\bR\.(drawable|mipmap|font|raw|layout|xml|color|string|style|dimen|bool|integer|attr|array|plurals|id|anim|animator|menu|navigation)\.([A-Za-z0-9_]+)")
RES_REF_RE = re.compile(r"\bRes\.(drawable|font|string)\.([A-Za-z0-9_]+)")
TYPE_ALIAS = {"string-array": "array", "integer-array": "array", "item": None}

def provided(module):
    prov = collections.defaultdict(set)
    base = ROOT / module / "src"
    for res_dir in base.glob("*/res"):
        for f in res_dir.rglob("*"):
            if not f.is_file():
                continue
            folder = f.parent.name
            rtype = folder.split("-")[0]
            name = f.name
            for ext in (".9.png", ".png", ".jpg", ".jpeg", ".webp", ".gif",
                        ".xml", ".ttf", ".otf", ".mp3", ".wav", ".ogg"):
                if name.endswith(ext):
                    name = name[: -len(ext)]; break
            else:
                name = f.stem
            if rtype == "values":
                text = f.read_text(encoding="utf-8", errors="ignore")
                for tag, nm in VALUES_DEF_RE.findall(text):
                    t = TYPE_ALIAS.get(tag, tag)
                    if t:
                        prov[t].add(nm)
                    # <item type="drawable" name="x">@drawable/y</item> aliases
                for m in re.finditer(r"<item\s+[^>]*type=\"(\w+)\"\s+[^>]*name=\"([^\"]+)\"", text):
                    prov[m.group(1)].add(m.group(2))
                for m in re.finditer(r"<item\s+[^>]*name=\"([^\"]+)\"\s+[^>]*type=\"(\w+)\"", text):
                    prov[m.group(2)].add(m.group(1))
                # declare-styleable generates styleable + its attrs
                for m in re.finditer(r"<declare-styleable\s+name=\"([^\"]+)\"", text):
                    prov["styleable"].add(m.group(1))
            else:
                prov[rtype].add(name)
    # resValue("string", "app_name", ...) in build.gradle.kts
    gradle = ROOT / module / "build.gradle.kts"
    if gradle.is_file():
        for t, nm in re.findall(r'resValue\("(\w+)",\s*"([^"]+)"', gradle.read_text(errors="ignore")):
            prov[t].add(nm)
    return prov

def references(module):
    refs = collections.defaultdict(list)  # (type,name) -> [where]
    base = ROOT / module / "src"
    for f in base.rglob("*"):
        if not f.is_file() or f.suffix not in (".xml", ".kt", ".java"):
            continue
        if "/res/" in str(f) and f.suffix != ".xml":
            continue
        text = f.read_text(encoding="utf-8", errors="ignore")
        rel = str(f.relative_to(ROOT))
        if f.suffix == ".xml":
            for m in REF_RE.finditer(text):
                if text[max(0, m.start()-8):m.start()].endswith("@android:"):
                    continue
                refs[(m.group(1), m.group(2).rstrip("."))].append(rel)
            for m in ATTR_REF_RE.finditer(text):
                refs[("attr", m.group(1))].append(rel)
            for parent in STYLE_PARENT_RE.findall(text):
                if "." not in parent:  # dotted parents are library themes
                    refs[("style", parent)].append(rel)
        else:
            # Only trust R.* when it is this module's own R (own import or
            # no R import at all); library R imports are not ours to check.
            imports = re.findall(r"^import\s+([\w.]+)\.R\s*$", text, re.M)
            own = {"app": "com.music.wavr", "tv": "com.music.wavr",
                   "wearos": "com.music.wavr.wear"}[module]
            if imports and own not in imports:
                continue
            for m in R_REF_RE.finditer(text):
                if text[max(0, m.start()-8):m.start()].endswith("android."):
                    continue
                refs[(m.group(1), m.group(2))].append(rel)
    return refs

missing_total = 0
app_prov = provided("app")
for module in MODULES:
    prov = provided(module)
    if module == "tv":
        # tv/build.gradle.kts: res.srcDir("../app/src/main/res")
        for k, v in app_prov.items():
            prov[k] |= v
    refs = references(module)
    missing = []
    for (rtype, name), wheres in sorted(refs.items()):
        if name in prov.get(rtype, set()):
            continue
        if (rtype, name) in LIB_OK:
            continue
        if rtype == "id":
            continue  # @+id definitions and library ids
        if rtype == "attr":
            continue  # attrs overwhelmingly come from appcompat/material
        missing.append((rtype, name, sorted(set(wheres))[:3]))
    print(f"== {module}: {sum(len(v) for v in prov.values())} provided, "
          f"{len(refs)} referenced, {len(missing)} missing")
    for rtype, name, wheres in missing:
        print(f"   MISSING {rtype}/{name}  <- {', '.join(wheres)}")
    missing_total += len(missing)

# Compose resources (sharedUi) vs Res.* references anywhere in app/sharedUi
comp = ROOT / "sharedUi/src/commonMain/composeResources"
comp_prov = collections.defaultdict(set)
if comp.is_dir():
    for f in comp.rglob("*"):
        if f.is_file():
            folder = f.parent.name.split("-")[0]
            if folder == "values":
                for tag, nm in VALUES_DEF_RE.findall(f.read_text(errors="ignore")):
                    if tag == "string":
                        comp_prov["string"].add(nm)
            else:
                comp_prov[folder].add(f.stem)
comp_refs = collections.defaultdict(list)
for mod in ("app", "sharedUi", "shared", "tv"):
    for f in (ROOT / mod).rglob("*.kt"):
        text = f.read_text(errors="ignore")
        for m in RES_REF_RE.finditer(text):
            comp_refs[(m.group(1), m.group(2))].append(str(f.relative_to(ROOT)))
comp_missing = [(t, n, sorted(set(w))[:3]) for (t, n), w in sorted(comp_refs.items())
                if n not in comp_prov.get(t, set())]
print(f"== composeResources: {sum(len(v) for v in comp_prov.values())} provided, "
      f"{len(comp_refs)} referenced, {len(comp_missing)} missing")
for t, n, w in comp_missing:
    print(f"   MISSING compose {t}/{n}  <- {', '.join(w)}")
missing_total += len(comp_missing)

# Drawables a library theme references at link time (run #5,
# 2026-12-24: drawable/ic_stat_icon + ic_stat_icon_mono not found).
# No source file in this repo references them, so the audit above
# cannot see the requirement; assert the providers exist.
for name in ("ic_stat_icon", "ic_stat_icon_mono"):
    if name not in app_prov.get("drawable", set()):
        print(f"   MISSING required drawable/{name} (library theme reference)")
        missing_total += 1

# Rename guard: the clean repo is com.music.wavr everywhere. A patch
# step unpacking pre-rename sources (classipod tarball) must not
# reintroduce the old package, or Kotlin compile fails minutes in.
old_pkg = []
for mod in ("app", "tv", "wearos", "shared", "sharedUi"):
    for f in (ROOT / mod).rglob("*.kt"):
        if "com.music.bitchord" in f.read_text(errors="ignore"):
            old_pkg.append(str(f.relative_to(ROOT)))
if old_pkg:
    print(f"== old package com.music.bitchord in {len(old_pkg)} Kotlin files:")
    for f in old_pkg[:20]:
        print(f"   OLD-PACKAGE {f}")
    missing_total += len(old_pkg)

print(f"\nTOTAL MISSING: {missing_total}")
sys.exit(1 if missing_total else 0)
