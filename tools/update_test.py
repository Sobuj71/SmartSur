"""আসল আপডেট পরীক্ষা: পুরোনো release বসিয়ে অ্যাপের ভেতর থেকেই নতুনটায় যাওয়া।"""
import os, re, sys, time
os.environ["ONLY"] = "none"
sys.path.insert(0, "tools")
import ui_test as t

def ver():
    m = re.search(r"versionName=(\S+)", t.sh("dumpsys", "package", t.PKG))
    return m.group(1) if m else "?"

def start():
    t.sh("am", "start", "-W", "-n", f"{t.PKG}/.MainActivity")

want = os.environ["WANT"]
old = ver()
t.results.append(f"info  শুরু {old}, লক্ষ্য {want}")
if os.environ.get("ALLOW") == "1":
    t.sh("appops", "set", t.PKG, "REQUEST_INSTALL_PACKAGES", "allow")
start(); time.sleep(20); t.shot("50_offer")
t.check("নিজে থেকে আপডেট পেয়েছে", t.find("New update") is not None)
t.tap("Install", 6); t.shot("51_after_tap")
if t.find("One-time permission needed") is not None:
    t.tap("Open", 4); t.shot("52_permission")
    n = next((x for x in t.nodes() if x.get("checkable") == "true"), None)
    if n is not None:
        x, y = t.center(n); t.sh("input", "tap", str(x), str(y)); time.sleep(2)
    t.back(); time.sleep(6); t.shot("53_back")
for b in ("Update", "UPDATE", "Install", "আপডেট"):
    if t.find(b) is not None:
        t.shot("54_confirm"); t.tap(b, 12); break
time.sleep(5)
t.check("নতুন সংস্করণ আগেরটার ওপর বসেছে", ver() == want, ver())
start(); time.sleep(6); t.tap("Menu"); t.tap("Settings", 2, True)
for _ in range(3): t.sh("input", "swipe", "500", "1900", "500", "300"); time.sleep(1)
t.shot("55_settings")
t.check("সেটিংসে নতুন সংস্করণ", t.find("Version " + want) is not None)
t.tap("Check", 6); t.shot("56_latest")
t.check("এটাই সবচেয়ে নতুন", t.find("You have the latest version") is not None)
t.finish()
