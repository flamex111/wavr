import base64 as b, getpass as g, json as j, re, sys, urllib.error as e, urllib.parse as u, urllib.request as r

P, G, R, Y, C, W, Z = "\033[38;5;213m", "\033[38;5;82m", "\033[38;5;196m", "\033[38;5;220m", "\033[38;5;45m", "\033[38;5;255m", "\033[0m"
API, APP, NODE, ROOT = "https://i.instagram.com/graphql/query", "124024574287414", "IGSettingsBooleanMutation", "xdt_api__v1__settings__set_bool"
LOGOUT_URL = "https://www.instagram.com/accounts/logout/ajax/"

def out(c, t): print(f"{c}{t}{Z}")

def get_uid(s):
    if not s or any(ord(c)<=32 or ord(c)>=127 or c in';,"\\' for c in s): raise ValueError("Please enter a valid session ID.")
    m = re.fullmatch(r"([1-9][0-9]*)(?::|%3[aA]).+", s)
    if not m: raise ValueError("The session ID format doesn't look right.")
    return m.group(1)

def auth_token(uid, s):
    data = {"ds_user_id": uid, "sessionid": s, "should_use_header_over_cookies": True}
    return "Bearer IGT:2:" + b.b64encode(j.dumps(data, separators=(",", ":")).encode()).decode()

def send(s, hide=True):
    uid, auth = get_uid(s), auth_token(get_uid(s), s)
    form = {
        "method": "post", "format": "json", "server_timestamps": "true", "locale": "user",
        "fb_api_req_friendly_name": NODE, "client_doc_id": "2669261950526978627082629536",
        "variables": j.dumps({"setting_id": "hide_followers_following_list", "allow_error_codes": True, "callsite": "account_privacy", "value": hide})
    }
    req = r.Request(API, data=u.urlencode(form).encode(), headers={
        "Authorization": auth, "Cookie": f"sessionid={s}; ds_user_id={uid}",
        "IG-INTENDED-USER-ID": uid, "X-IG-App-ID": APP, "X-Auth-Type": "instagram",
        "User-Agent": "Instagram 453.0.0", "Content-Type": "application/x-www-form-urlencoded",
        "Accept-Encoding": "identity", "X-GraphQL-Client-Library": "pando", "X-FB-Friendly-Name": NODE
    }, method="POST")

    client = r.build_opener(r.ProxyHandler({}))
    try:
        with client.open(req, timeout=15) as resp:
            raw = resp.read(1048577)
            if len(raw) > 1048576: raise RuntimeError("Server response was too large.")
            return j.loads(raw)
    except e.HTTPError as err:
        with err: raw = err.read(16385)
        details = {}
        try:
            d = j.loads(raw) if len(raw) <= 16384 else {}
            if isinstance(d, dict): details = {k: d[k] for k in ("message", "error_type", "status", "code") if isinstance(d.get(k), (str, int, bool))}
        except (ValueError, UnicodeError): pass
        msg = j.dumps(details) if details else "No additional information."
        for secret in sorted({auth, auth.split(":")[-1], s, u.unquote(s), u.quote(s, safe="")}, key=len, reverse=True):
            if secret: msg = msg.replace(secret, "<REDACTED>")
        raise RuntimeError(f"Request failed (HTTP {err.code}): {msg[:1500]}") from None

def check(data, expect_true=True):
    if not isinstance(data, dict) or data.get("errors") or data.get("error") or data.get("status") == "fail": return False
    values = data.get("data")
    if not isinstance(values, dict): return False
    found = [v for k, v in values.items() if k == ROOT or k.startswith(ROOT + "(")]
    if len(found) != 1 or not isinstance(found[0], dict): return False
    res = found[0]
    return res.get("value") is expect_true and not any(res.get(k) for k in ("error_name_value", "errorNameValue", "fallback_message", "fallbackMessage"))

def logout(s):
    try:
        uid = get_uid(s)
        client = r.build_opener(r.ProxyHandler({}))
        csrf = ""
        try:
            req = r.Request("https://www.instagram.com/", headers={
                "Cookie": f"sessionid={s}; ds_user_id={uid}",
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36",
            })
            with client.open(req, timeout=15) as resp:
                for h in resp.headers.get_all("Set-Cookie", []):
                    if "csrftoken=" in h:
                        csrf = h.split("csrftoken=")[1].split(";")[0]
                        break
        except Exception as err:
            out(R, f"Logout failed: could not reach Instagram ({err})")
            return 1

        if not csrf:
            out(R, "Logout failed: could not get CSRF token from Instagram.")
            return 1

        logout_req = r.Request(
            LOGOUT_URL,
            data=b"",
            headers={
                "Cookie": f"sessionid={s}; csrftoken={csrf}; ds_user_id={uid}",
                "X-CSRFToken": csrf,
                "X-Instagram-AJAX": "1",
                "X-Requested-With": "XMLHttpRequest",
                "Referer": "https://www.instagram.com/",
                "Origin": "https://www.instagram.com",
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36",
            },
            method="POST"
        )
        try:
            with client.open(logout_req, timeout=15) as resp:
                resp.read(1048577)
                out(G, f"Logged out of Instagram successfully. (HTTP {resp.status})")
                return 0
        except e.HTTPError as err:
            with err: raw = err.read(16385)
            out(R, f"Logout request returned HTTP {err.code}: {raw[:300]}")
            return 1
    except ValueError as err:
        out(Y, str(err))
        return 1
    except Exception as err:
        out(R, f"Logout failed: {err}")
        return 1

def launch(session_id=None, hide=True):
    try:
        if session_id is None:
            s = g.getpass(f"{C}Session ID: {Z}").strip()
        else:
            s = session_id.strip()
        if check(send(s, hide), expect_true=hide): out(G, "Successful."); return 0
        raise RuntimeError("Instagram couldn't verify the privacy setting.")
    except RuntimeError as err: out(R, str(err))
    except (e.URLError, TimeoutError, OSError): out(R, "Connection failed. Please check your internet and try again.")
    except j.JSONDecodeError: out(R, "Couldn't read Instagram's response.")
    except ValueError as err: out(Y, str(err))
    return 1

if __name__ == "__main__":
    try:
        if len(sys.argv) > 1 and sys.argv[1] == "--stdin":
            sid = sys.stdin.readline().rstrip("\r\n")
            action = sys.argv[2] if len(sys.argv) > 2 else "hide"
        else:
            sid = sys.argv[1] if len(sys.argv) > 1 else None
            action = sys.argv[2] if len(sys.argv) > 2 else "hide"
        if action == "logout":
            sys.exit(logout(sid))
        hide = action != "unhide"
        sys.exit(launch(sid, hide))
    except KeyboardInterrupt: out(Y, "\nCancelled. Check your account settings before running again."); sys.exit(130)
