import sys,glob
root=sys.argv[1] if len(sys.argv)>1 else "."
n=0
for F in glob.glob(root+"/shared/src/**/spotify/SpotifyImporter.kt", recursive=True):
    s=open(F).read()
    # 1) matchTrack: no confident match must not fall back to the top search
    #    result (another artist's same-title upload).
    a=") ?: candidates.firstOrNull()"
    b=""") // no silent firstResult fallback: a wrong artist is worse than "not found" """
    if a not in s: print("pattern1 missing",F)
    else: s=s.replace(a,b,1); n+=1
    # 2) batch import path: same fallback on the language-filtered list
    a2="""TrackMatcher.best(nonConflictingCandidates, target)
                            ?: nonConflictingCandidates.firstOrNull()
                            ?: bestMatch"""
    b2="""TrackMatcher.best(nonConflictingCandidates, target)
                            ?: bestMatch"""
    if a2 not in s: print("pattern2 missing",F)
    else: s=s.replace(a2,b2,1); n+=1
    # 3) batch import: same silent fallback on the unfiltered list
    a3="val bestMatch = TrackMatcher.best(candidates, target) ?: candidates.firstOrNull()"
    b3="val bestMatch = TrackMatcher.best(candidates, target)"
    if a3 not in s: print("pattern3 missing",F)
    else: s=s.replace(a3,b3,1); n+=1
    open(F,"w").write(s); print("ui68 ok",F)
print("edits",n)
