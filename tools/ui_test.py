"""Emulator-এ SmartSur চালিয়ে প্রতিটি পর্দার ছবি তোলা ও মূল কাজ যাচাই।"""
import os, re, subprocess, time, xml.etree.ElementTree as ET

OUT = "shots"
os.makedirs(OUT, exist_ok=True)
PKG = "com.sobuj.smartsur"
results = []

def sh(*a, **k):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True, **k).stdout

def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def nodes():
    # চলার সময় পর্দা বদলাতে থাকে, তাই পড়ার মুহূর্তে থামানো
    was = playing()
    if was:
        sh("cmd", "media_session", "dispatch", "pause"); time.sleep(.6)
    try:
        return dump()
    finally:
        if was:
            sh("cmd", "media_session", "dispatch", "play"); time.sleep(.4)

def dump():
    for _ in range(4):
        sh("rm", "-f", "/sdcard/u.xml"); sh("uiautomator", "dump", "/sdcard/u.xml")
        try:
            return list(ET.fromstring(sh("cat", "/sdcard/u.xml")).iter("node"))
        except ET.ParseError:
            time.sleep(1)
    return []

def find(s, last=False):
    all_ = nodes()
    for n in reversed(all_) if last else all_:
        if s == n.get("text") or s == n.get("content-desc"):
            return n
    for n in all_:
        if s in n.get("text", "") or s in n.get("content-desc", ""):
            return n

def center(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2

def tap(s, wait=1.5, last=False):
    n = find(s, last)
    ok = n is not None
    if ok:
        x, y = center(n)
        sh("input", "tap", str(x), str(y))
        time.sleep(wait)
    else:
        results.append(f"FAIL  পাওয়া যায়নি: {s}")
    return ok

def song_rows():
    # গানের সারিতে হয় "ভিউ", নয়তো উৎস "YouTube Music" লেখা থাকে
    return find("ভিউ") is not None or find("YouTube Music") is not None

def tabs_start(end=False):
    """লাইব্রেরির ট্যাবের সারি প্রথমে ফেরানো; সারিটা যেখানেই থাকুক।"""
    n = next((x for x in dump() if x.get("text") in ("অ্যালবাম", "শিল্পী", "ফোল্ডার", "Albums", "Artists", "Folders")), None)
    y = str(center(n)[1]) if n is not None else "560"
    sh("input", "swipe", *(("1000", y, "100", y) if end else ("100", y, "1000", y)), "200")

def back():
    sh("input", "keyevent", "4")
    time.sleep(1.2)

def check(name, ok, extra=""):
    results.append(f"{'ok  ' if ok else 'FAIL'}  {name} {extra}")

def playing():
    m = re.search(r"SmartSur.*?state=PlaybackState \{state=(?:PLAYING\()?(\d)", sh("dumpsys", "media_session"), re.S)
    return bool(m) and m.group(1) == "3"

NAV = ("হোম", "আবিষ্কার", "বাছাই", "অ্যাকাউন্ট", "Home", "Explore", "Taste", "Account")

def menu(item):
    if item not in NAV:
        tap("মেনু")
    tap(item, 2, True)

def finish():
    crash = sh("logcat", "-d", "-b", "crash")
    check("কোনো crash নেই", PKG not in crash)
    open(f"{OUT}/crash.txt", "w").write(crash)
    open(f"{OUT}/results.txt", "w").write("\n".join(results))
    print("\n".join(results)); print(crash[:6000])

def signin():
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(6)
    menu("সেটিংস"); sh("input", "swipe", "500", "1900", "500", "300"); time.sleep(1.5); shot("32b_settings")
    menu("আমার YouTube"); shot("33_signin")
    check("Sign in বোতাম", find("Google দিয়ে sign in") is not None)
    tap("Google দিয়ে sign in", 10); shot("34_signin_pressed")
    back(); time.sleep(2); shot("35_signin_back")

CONTENT = ("নদীর ধারে", "বৃষ্টির শব্দ", "শেষ বিকেল", "পরীক্ষা শিল্পী", "গ্রামের পথ", "Language / ভাষা", "বাংলা")

def english_only(page):
    left = {v for n in nodes() for v in (n.get("text", ""), n.get("content-desc", ""))
            if re.search("[\u0980-\u09ff]", v) and not any(c in v for c in CONTENT)}
    check(f"English: {page}", not left, str(sorted(left))[:300] if left else "")

def lang(menu_name, settings, choice):
    tap(menu_name); tap(settings, 2, True); tap("Language / ভাষা"); tap(choice, 4, True)

def language():
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(12)
    check("প্রথমবার English", find("Explore") is not None)
    shot("L1_home_en")   # হোমে অনলাইন গানের বাংলা নাম থাকে
    for item in ["Explore", "Phone songs", "Taste", "Account", "Favorites", "Playlists", "History", "My YouTube", "Settings"]:
        if item not in NAV: tap("Menu")
        tap(item, 7 if item == "Taste" else 2, True); shot("L2_" + item.replace(" ", "_") + "_en"); english_only(item) if item != "Explore" else None
    sh("input", "swipe", "500", "1900", "500", "300"); time.sleep(1.5); shot("L3_settings2_en"); english_only("Settings নিচে")
    tap("Menu"); shot("L3b_menu_en"); english_only("মেনু"); back(); tap("Menu"); tap("Phone songs", 2, True)
    for t in ["Playlists", "Albums", "Artists", "Folders", "For you"]:
        tap(t); shot("L3_lib_" + t.replace(" ", "_")); english_only(t)
    tabs_start(); time.sleep(1); tap("Songs")
    tap("Blue Morning", 3); tap("Open player", 2, True); shot("L4_player_en"); english_only("player"); tap("Open queue"); shot("L4b_queue_en"); english_only("queue"); tap("Suggested", 2); shot("L4d_related_en"); english_only("related"); tap("Lyrics", 2); shot("L4c_lyrics_en"); check("গানের কথা পড়া", find("SmartSur test line one") is not None); back()
    tap("Sleep timer"); shot("L5_sleep_en"); english_only("sleep timer"); back()
    tap("More", 1.5); shot("L6_menu_en"); english_only("player মেনু"); tap("Equalizer"); english_only("equalizer"); back(); back()
    lang("Menu", "Settings", "বাংলা"); shot("L7_settings_bn")
    check("বাংলায় বদলেছে", find("চেহারা") is not None)
    tap("মেনু"); shot("L8_menu_bn"); check("মেনু বাংলায়", find("প্লেলিস্ট") is not None); back()
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(6)
    check("বন্ধ করে খুললেও বাংলা", find("আবিষ্কার") is not None); shot("L9_home_bn")

def library_search():
    """ফোনের গান খোঁজা লাইব্রেরির ভেতরে: লিখলেই ফল, Back-এ মোছে।"""
    menu("ফোনের গান"); tap("লাইব্রেরিতে খুঁজুন"); sh("input", "text", "blue"); time.sleep(1.5); shot("22_search_phone")
    check("লাইব্রেরিতে খোঁজা", find("Blue Morning") is not None and find("Night Drive") is None)
    sh("input", "keyevent", "111"); time.sleep(1); tap("খোঁজা মুছুন"); check("খোঁজা মুছলে সব গান", find("Night Drive") is not None)

def look():
    """নতুন চেহারার প্রতিটা পাতা, লাইন ধরে চলা গানের কথা, আর লাইব্রেরির খোঁজা।"""
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(10); shot("A0_home")
    sh("input", "swipe", "500", "1700", "500", "600"); time.sleep(1.5); shot("A1_home2")
    menu("আবিষ্কার"); time.sleep(3); shot("A2_explore"); menu("বাছাই"); time.sleep(4); shot("A3_taste")
    library_search(); shot("A4_library"); tap("Evening Loop", 3); shot("A5_mini")
    tap("player খুলুন", 2, True); shot("A6_player"); tap("কথা দেখুন", 2); shot("A7_lyrics")
    def lit():
        sh("cmd", "media_session", "dispatch", "pause"); time.sleep(.5)
        return next((n.get("text") for n in dump() if n.get("selected") == "true" and n.get("text", "").startswith("timed line")), None)
    sh("cmd", "media_session", "dispatch", "play"); time.sleep(1); one = lit(); sh("cmd", "media_session", "dispatch", "play"); time.sleep(6); two = lit(); shot("A8_lyrics_later")
    check("গানের কথা গানের সাথে এগোয়", one != two and two is not None, f"{one} → {two}")
    tap("timed line 2", 1); three = lit(); check("লাইনে চাপলে গান সেখানে যায়", three == "timed line 2", str(three))
    back(); back(); tap("Blue Morning", 3); tap("player খুলুন", 2, True); tap("কথা দেখুন", 2); shot("A9_plain")
    tap("গানের সাথে মেলান", 1.5); shot("A10_sync")
    n = find("লাইন শুরু হলো")
    if n is not None:
        x, y = center(n)
        sh("cmd", "media_session", "dispatch", "play")
        for _ in range(2): time.sleep(1.5); sh("input", "tap", str(x), str(y))
        time.sleep(2); check("নিজে মেলানো গানের কথা থাকে", find("গানের সাথে মেলান") is None and find("SmartSur test line one") is not None); shot("A11_synced")
    tap("সাজেশন", 1.5); shot("A12_related"); back()
    tap("এই গানের ভিডিও খুঁজুন", 7); shot("A12b_video_search"); check("ভিডিও বোতামে খোঁজা খোলে", find("Blue Morning Test Tone") is not None)
    rows = [x for x in nodes() if " • " in x.get("text", "")]
    if rows: x, y = center(rows[0]); sh("input", "tap", str(x), str(y)); time.sleep(8); shot("A12c_video"); back(); tap("ভিডিও বন্ধ করুন", 2)
    back(); tap("Blue Morning", 3)
    tap("অ্যালবাম"); shot("A13_albums"); tap("শিল্পী"); n = find("পরীক্ষা শিল্পী")
    if n is not None: x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(2); shot("A14_artist"); back()
    tap("মেনু"); shot("A15_menu"); back()
    menu("সেটিংস"); tap("থিম"); tap("হালকা", 3); shot("A16_light_settings"); menu("হোম"); time.sleep(3); shot("A17_light_home"); tap("player খুলুন", 2, True); shot("A18_light_player")

def home_used():
    """কয়েকটা গান বারবার চালিয়ে "বেশি শোনা" ও সপ্তাহের অংশ দেখা।"""
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(6)
    menu("ফোনের গান"); tap("Blue Morning", 3)
    for k in ["next", "next", "previous", "previous", "next", "next"]:
        sh("cmd", "media_session", "dispatch", k); time.sleep(1.5)
    menu("হোম"); time.sleep(5); shot("60_dial"); check("স্পিড ডায়ালে শোনা গান", find("Blue Morning") is not None)
    tap("Blue Morning", 2); check("স্পিড ডায়াল থেকে চলে", playing())
    menu("ফোনের গান"); tabs_start(True); time.sleep(1); tap("আপনার জন্য", 2); seen = set()
    for i in range(5):
        for s in ["আপনার বেশি শোনা গান", "আপনার এই সপ্তাহ"]:
            if s not in seen and find(s) is not None:
                seen.add(s)
        shot(f"60_home_{i}")
        sh("input", "swipe", "500", "1450", "500", "750"); time.sleep(1.5)
    check("বেশি শোনা গান", "আপনার বেশি শোনা গান" in seen); check("এই সপ্তাহ", "আপনার এই সপ্তাহ" in seen)

def front():
    return PKG in "".join(l for l in sh("dumpsys", "activity", "activities").splitlines() if "topResumedActivity" in l)

def back_test():
    """Settings থেকে নানাভাবে বের হলে অ্যাপ খোলা থাকে কি না।"""
    swipe = lambda: (sh("input", "swipe", "2", "1200", "500", "1200", "150"), time.sleep(1.8))
    def begin():
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(5)
    begin(); menu("সেটিংস"); back(); check("সেটিংস → Back: অ্যাপ খোলা", front()); shot("70_back")
    begin(); menu("সেটিংস"); swipe(); check("সেটিংস → পাশ থেকে টান: অ্যাপ খোলা", front()); shot("71_swipe")
    begin(); menu("ফোনের গান"); menu("সেটিংস"); back()
    check("লাইব্রেরি → সেটিংস → Back: অ্যাপ খোলা", front()); check("আগের পাতায় (লাইব্রেরি) ফেরে", find("অ্যালবাম") is not None); shot("72_library")
    begin(); menu("সেটিংস"); tap("থিম"); tap("হালকা", 3); back(); check("থিম বদলে Back: অ্যাপ খোলা", front()); shot("73_theme")
    begin(); menu("সেটিংস"); sh("input", "swipe", "500", "1700", "500", "900"); time.sleep(1.2); tap("ইকুয়ালাইজার"); back(); check("ডায়ালগ বন্ধ, অ্যাপ খোলা", front()); back(); check("তারপর Back: অ্যাপ খোলা", front())
    begin(); menu("সেটিংস"); back(); back(); check("দুবার Back: অ্যাপ খোলা", front()); shot("74_twice")
    sh("input", "keyevent", "4"); sh("input", "keyevent", "4"); time.sleep(2); check("হোমে পরপর দুবার Back: অ্যাপ থেকে বের হয়", not front())

def smooth():
    """আঙুলের সাথে নড়া: তালিকা ওঠা-নামা, ছবি বড় করা, পাশে টেনে গান বদল, টেনে নামানো ও তোলা।"""
    size = re.findall(r"\d+", sh("wm", "size")); w, h = int(size[0]), int(size[1])
    def move(x1, y1, x2, y2, ms=300, wait=1.2):
        sh("input", "swipe", *[str(int(v)) for v in (x1, y1, x2, y2, ms)]); time.sleep(wait)
    def title():
        m = re.search(r"description=([^,\n]*)", sh("dumpsys", "media_session")); return m and m.group(1)
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(6)
    menu("ফোনের গান"); tap("Blue Morning", 3)
    n = find("player খুলুন"); x, y = center(n)
    move(x, y, x, h * .2, 350); check("mini টেনে player খোলে", find("তালিকা খুলুন") is not None); shot("80_player")
    p = subprocess.Popen(["adb", "shell", "input", "swipe", str(w // 2), str(int(h * .95)), str(w // 2), str(int(h * .45)), "2500"]); time.sleep(1.9); shot("81_half"); p.wait(); time.sleep(1)
    shot("82_list"); check("তালিকা ওপরে ওঠে", find("তালিকা বন্ধ করুন") is not None)
    names = lambda: [n.get("text") for n in nodes() if n.get("text") in ("Evening Loop", "Night Drive", "Slow River", "নদীর ধারে", "বৃষ্টির শব্দ")]
    one = names(); sh("input", "draganddrop", str(w - 70), str(int(h * .62)), str(w - 70), str(int(h * .41)), "1500"); time.sleep(1.5); two = names()
    check("queue টেনে সাজানো", one != two and sorted(one) == sorted(two), f"{one} → {two}"); shot("82b_moved")
    back(); check("Back-এ তালিকা নামে", find("তালিকা খুলুন") is not None)
    tap("তালিকা খুলুন"); move(w / 2, h * .11, w / 2, h * .7); check("টেনে তালিকা নামে", find("তালিকা খুলুন") is not None)
    sh("input", "tap", str(w // 2), str(int(h * .3))); time.sleep(1); shot("83_zoom")
    sh("input", "tap", str(w // 2), str(int(h * .3))); time.sleep(1); shot("84_zoom_back")
    sh("cmd", "media_session", "dispatch", "play"); a = title(); move(w * .8, h * .3, w * .15, h * .3, 250, 2.5); b = title(); check("পাশে টানলে পরের গান", a != b, f"{a} → {b}"); shot("85_next")
    move(w * .2, h * .3, w * .85, h * .3, 250, 2.5); check("উল্টো টানলে আগের গান", title() == a, str(title()))
    move(w / 2, h * .3, w / 2, h * .33, 200); check("অল্প টানলে player থাকে", find("তালিকা খুলুন") is not None)
    good = 0
    for i in range(8):
        if i % 2: sh("input", "tap", str(w // 2), str(int(h * .3)))   # চাপার পরপর টান
        move(w / 2, h * .25, w / 2, h * .8, 300)
        if find("তালিকা খুলুন") is None: good += 1
        else: shot(f"86_stuck_{i}")
        tap("player খুলুন", 1.5, True) if i < 7 and find("তালিকা খুলুন") is None else None
    check("নিচে টানলে player নামে", good == 8 and playing(), f"{good}/8"); shot("86_closed")
    sh("dumpsys", "gfxinfo", PKG, "reset"); tap("player খুলুন", 1, True)
    for _ in range(3):
        move(w / 2, h * .95, w / 2, h * .3, 400, .6); move(w / 2, h * .11, w / 2, h * .8, 400, .6)
    results.append("info  " + " | ".join(l.strip() for l in sh("dumpsys", "gfxinfo", PKG).splitlines() if re.search("Total frames|Janky frames:|50th perc|90th perc|Slow UI thread|Slow issue draw", l)))

def smooth_video():
    size = re.findall(r"\d+", sh("wm", "size")); w, h = int(size[0]), int(size[1])
    def move(x1, y1, x2, y2, ms=300, wait=1.5):
        sh("input", "swipe", *[str(int(v)) for v in (x1, y1, x2, y2, ms)]); time.sleep(wait)
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(9)
    n = find("ঝটপট বাছাই")
    if n is None:
        results.append("FAIL  হোমে YouTube সারি আসেনি (সীমা শেষ হতে পারে)"); shot("90_none"); return
    y = center(n)[1]; sh("input", "tap", str(w // 4), str(y + int(h * .05))); time.sleep(12); shot("90_video")
    check("ভিডিও পাতা", find("পরের ভিডিও") is not None)
    n = find("এরপর"); x, y = center(n); results.append(f"info  এরপর: {n.get('text')!r} {x},{y}")
    move(x, y, x, h * .4); shot("91_video_list"); check("ভিডিওর তালিকা ওঠে, ভিডিও থাকে", center(find("এরপর"))[1] < y - h * .1)
    back(); check("Back-এ তালিকা নামে", find("পরের ভিডিও") is not None and abs(center(find("এরপর"))[1] - y) < 20)
    tap("ভিডিওর quality"); shot("92_quality"); check("quality-র নির্দেশনা", find("Auto") is not None); back()
    n = find("ভিডিও পছন্দ"); x2, y2 = center(n); move(w * .3, y2 - h * .07, w * .3, h * .95, 250); shot("93_video_mini"); check("টেনে ভিডিও পাতা নামে", find("ভিডিও বন্ধ করুন") is not None)
    tap("ভিডিও বন্ধ করুন", 2)

def video_info():
    """YouTube player: লাইক-কমেন্টের সংখ্যা, কমেন্টের পাতা, আর নিচের দুই পাতা।"""
    sh("settings", "put", "secure", "immersive_mode_confirmations", "confirmed")   # Android-এর একবারের বার্তা
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(9)
    n = find("ঝটপট বাছাই"); size = re.findall(r"\d+", sh("wm", "size")); w, h = int(size[0]), int(size[1])
    y = center(n)[1]; sh("input", "tap", str(w // 4), str(y + int(h * .05))); time.sleep(12); shot("V1_page")
    if find("ভিডিও বড় পর্দায়") is not None:   # শুধু ভিডিও মোডে থাকে
        tap("ভিডিও বড় পর্দায়", 4); shot("V1b_full"); check("বড় পর্দায় আড়াআড়ি", bool(re.search("mCurrentRotation=ROTATION_(90|270)", sh("dumpsys", "window", "displays")))); back(); time.sleep(2)
    check("প্লেয়ারের বোতাম আছে", find("পরের ভিডিও") is not None)
    for _ in range(8):
        if find("কমেন্ট দেখুন") is not None: break
        tap("পরের ভিডিও", 5)
    tap("কমেন্ট দেখুন", 6); shot("V2_comments"); check("কমেন্ট আসে", find("লাইক") is not None); back()
    tap("সাজেশন", 8); shot("V3_related"); check("কাছাকাছি গান আসে", find("এখন আনা যাচ্ছে না") is None and sum(" • " in x.get("text", "") for x in nodes()) > 3)
    tap("এরপর", 2); shot("V4_next"); check("এরপর তালিকা", find("queue থেকে সরান") is not None)
    back(); tap("আগের ভিডিও", 6); tap("সাজেশন", 8); shot("V6_related2"); check("আরেকটা গানের কাছাকাছি", find("এখন আনা যাচ্ছে না") is None and sum(" • " in x.get("text", "") for x in nodes()) > 3)
    back(); shot("V5_back"); check("Back-এ তালিকা নামে", find("পরের ভিডিও") is not None)

def backup():
    """ক্লাউড ব্যাকআপ: পরীক্ষার server-এ পুরো চক্র; নতুন ফোন ধরতে অ্যাপ মুছে গানগুলোর চাবি বদলানো হয়।"""
    import html, json, sqlite3
    subprocess.run(["adb", "root"]); time.sleep(4); subprocess.run(["adb", "wait-for-device"])
    D = f"/data/data/{PKG}/shared_prefs"
    def ids():
        q = sh("content", "query", "--uri", "content://media/external/audio/media", "--projection", "_id:title")
        return {m[1]: f"content://media/external/audio/media/{m[0]}" for m in re.findall(r"_id=(\d+), title=(.*)", q)}
    def prefs(name="smartsur"):
        x = ET.fromstring(sh("cat", f"{D}/{name}.xml"))
        return {n.get("name"): [i.text for i in n] if n.tag == "set" else n.text if n.tag == "string" else n.get("value") for n in x}
    def write(name, body):
        sh("am", "force-stop", PKG); time.sleep(1)
        open("/tmp/p.xml", "w").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n{body}\n</map>")
        subprocess.run(["adb", "push", "/tmp/p.xml", f"{D}/{name}.xml"], capture_output=True)
        sh(f"chown $(stat -c %u:%g /data/data/{PKG}) {D}/{name}.xml; restorecon -R /data/data/{PKG}")
    def hashed(s):
        h = 0
        for c in s: h = (h * 31 + ord(c)) & 0xffffffff
        return format(h, "x")
    def cloud(): return sqlite3.connect("/tmp/backup.db").execute("SELECT data_json, updated_at FROM backups").fetchone()
    def start(): sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(9)
    def page(): sh("am", "start", "-W", "-n", f"{PKG}/.CloudBackupActivity"); time.sleep(3)
    def fill(*vals):
        for i, v in enumerate(vals):
            f = [n for n in nodes() if n.get("class") == "android.widget.EditText"]
            if i >= len(f) or f[i].get("text") == v: continue
            x, y = center(f[i]); sh("input", "tap", str(x), str(y)); time.sleep(1); sh("input", "text", v); time.sleep(.5)
            if "mInputShown=true" in sh("dumpsys", "input_method"): back()   # শুধু কীবোর্ড নামে
    def code():
        n = next((x for x in nodes() if re.fullmatch(r"([A-Z2-9]{5}-){3}[A-Z2-9]{5}", x.get("text", ""))), None)
        return n.get("text") if n is not None else None
    word = "first-pass-1"
    def sign(): fill("me@test.com", word); tap("Sign in now", 5)
    a = ids(); blue, night = a["Blue Morning"], a["Night Drive"]
    j = lambda o: html.escape(json.dumps(o, ensure_ascii=False))
    song = {"t": "Online Song", "a": "Someone", "i": "", "d": 1000, "s": "", "u": "https://www.youtube.com/watch?v=abcdefghijk"}
    write("smartsur", f'''<set name="fav"><string>{blue}</string><string>yt:abcdefghijk</string></set>
<string name="yt:abcdefghijk">{j(song)}</string><string name="playlists">{j({"Trip": [night, blue]})}</string>
<string name="l_pins">{j([blue])}</string><string name="plays">{j({blue: 7})}</string><long name="n_sort" value="1" /><long name="n_theme" value="1" />''')
    sh(f"mkdir -p /data/data/{PKG}/files/lyrics; echo 'my own words' > /data/data/{PKG}/files/lyrics/{hashed(blue)}.lrc; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/files; restorecon -R /data/data/{PKG}")
    start(); page(); shot("K1_signin"); tap("New here? Create an account"); fill("me@test.com", word); shot("K1b_signup"); tap("Create my account", 5)
    first = code(); shot("K2_code"); check("নতুন অ্যাকাউন্টে উদ্ধার কোড দেখায়", first is not None); tap("I saved it", 2); check("লগইন হয়", find("Backup Now") is not None)
    tap("Backup Now", 5); shot("K3_done"); c = cloud(); check("server-এ ব্যাকআপ জমে", c is not None)
    o = json.loads(c[0]) if c else {}
    check("সব কিছু যায়", len(o.get("fav", [])) == 2 and "Trip" in o.get("playlists", {}) and o.get("pins") and o.get("lyrics") and o.get("settings", {}).get("n_theme") == 1, str(o)[:300])
    # নতুন ফোন: সব মুছে গানগুলো আবার বসানো, তাই চাবি আলাদা; Night Drive আপাতত নেই
    sh("pm", "clear", PKG); sh("pm", "grant", PKG, "android.permission.READ_MEDIA_AUDIO"); sh("pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    path = lambda t: re.search(r"_data=(.*)", sh("content", "query", "--uri", a[t], "--projection", "_data")).group(1).strip()
    pb, pn = path("Blue Morning"), path("Night Drive")
    def scan(p): sh("content", "call", "--uri", "content://media", "--method", "scan_file", "--arg", p); time.sleep(2)
    for p in (pb, pn): sh("mv", p, "/data/local/tmp/" + os.path.basename(p)); scan(p)
    sh("cp", "/data/local/tmp/" + os.path.basename(pb), pb); scan(pb)
    b = ids(); check("পরীক্ষার গানের চাবি সত্যিই বদলেছে", b.get("Blue Morning") not in (None, blue) and "Night Drive" not in b, str(b)); nb = b.get("Blue Morning")
    start(); page(); sign(); time.sleep(3); shot("K4_restored"); p = prefs()
    check("পছন্দ ফেরে, নতুন চাবিতে", set(p.get("fav", [])) == {nb, "yt:abcdefghijk"}, str(p.get("fav")))
    trip = json.loads(p.get("playlists", "{}")).get("Trip", [])
    check("প্লেলিস্ট ফেরে, না থাকা গান মনে থাকে", len(trip) == 2 and trip[0].startswith("lost:") and trip[1] == nb, str(trip))
    check("স্পিড ডায়াল, গণনা, সেটিংস", json.loads(p.get("l_pins", "[]")) == [nb] and json.loads(p.get("plays", "{}")).get(nb) == 7 and p.get("n_theme") == "1", str(p)[:400])
    check("নিজের গানের কথা", "my own words" in sh("cat", f"/data/data/{PKG}/files/lyrics/{hashed(nb)}.lrc"))
    back(); time.sleep(5); shot("K5_app"); check("ফেরানোর পর অ্যাপে ফেরা যায়", find("Settings") is not None and find("Sign in now") is None)
    sh("am", "force-stop", PKG)
    sh("cp", "/data/local/tmp/" + os.path.basename(pn), pn); scan(pn); nn = ids().get("Night Drive")
    start(); time.sleep(2); trip = json.loads(prefs().get("playlists", "{}")).get("Trip", [])
    check("গানটা ফোনে এলে নিজেই জোড়ে", nn is not None and trip == [nn, nb], str(trip))
    # অটো-ব্যাকআপ: শেষটা অনেক আগের দেখানো
    q = prefs("smartsur_cloud_prefs"); was = cloud()[1]
    base = f'<string name="token">{q["token"]}</string><string name="email">me@test.com</string><string name="schedule">daily</string><boolean name="synced" value="true" />'
    write("smartsur_cloud_prefs", base + f'<long name="last_backup_at" value="{was - 2 * 3600000}" />'); start(); time.sleep(6)
    check("দিন না পেরোলে নিজে চলে না", cloud()[1] == was)
    write("smartsur_cloud_prefs", base + f'<long name="last_backup_at" value="{was - 25 * 3600000}" />'); start(); time.sleep(6)
    check("দিন পেরোলে নিজে ব্যাকআপ হয়", cloud()[1] > was)
    # লগইনের মেয়াদ শেষ
    write("smartsur_cloud_prefs", base.replace(q["token"], "bad.token") + f'<long name="last_backup_at" value="{was}" />'); start(); page(); tap("Backup Now", 5); shot("K6_expired")
    check("মেয়াদ শেষে আবার লগইন চায়, ইমেইল মনে থাকে", find("me@test.com") is not None and find("Sign in now") is not None)
    sign(); check("আবার লগইন হয়", find("Backup Now") is not None)
    # পাসওয়ার্ড বদল
    tap("Change password", 2); fill("second-pass-2", "second-pass-X"); tap("Save password", 2); check("না মিললে নেয় না", find("Save password") is not None)
    tap("Cancel", 2); tap("Change password", 2)
    fill("second-pass-2", "second-pass-2"); shot("K7_change"); tap("Save password", 5); check("পাসওয়ার্ড বদলায়, লগইন থাকে", find("Password changed") is not None and find("Backup Now") is not None)
    tap("Backup Now", 5); check("বদলের পর ব্যাকআপ চলে", find("Backup complete") is not None)
    tap("Sign Out", 2); sign(); check("পুরোনো পাসওয়ার্ড চলে না", find("Wrong email or password") is not None)
    # ভুলে গেলে
    tap("Forgot password?", 2); fill("me@test.com", first or "x", "third-pass-3"); shot("K8_forgot"); tap("Set new password", 5)
    second = code(); shot("K9_newcode"); check("উদ্ধার কোডে নতুন পাসওয়ার্ড, নতুন কোড", second is not None and second != first); tap("I saved it", 2)
    check("ভুলে গেলেও ব্যাকআপে ফেরা যায়", find("Backup Now") is not None and find("Restored") is not None); shot("K10_back")
    # আগের PIN-এর অ্যাকাউন্ট
    import hashlib
    db = sqlite3.connect("/tmp/backup.db"); db.execute("INSERT INTO users (id, email, auth_type, pin_hash, created_at) VALUES ('old', 'pin@test.com', 'pin', ?, 1)", (hashlib.sha256(b"pin@test.com:4321").hexdigest(),)); db.commit(); db.close()
    tap("Sign Out", 2); f = [n for n in nodes() if n.get("class") == "android.widget.EditText"][0]
    if f.get("text") not in ("", "Email address"): x, y = center(f); sh("input", "tap", str(x), str(y)); sh("input", "keyevent", "123"); [sh("input", "keyevent", "67") for _ in range(30)]
    fill("pin@test.com", "4321"); tap("Sign in now", 6); check("PIN-এ ঢুকে কোড আসে", code() is not None); tap("I saved it", 2)
    shot("K11_pin"); check("PIN-এর বদলে পাসওয়ার্ড চায়", find("Replace your PIN with a password") is not None)

def notif():
    """নোটিফিকেশন ও লক স্ক্রিন: গান চালিয়ে দুই জায়গাতেই দেখা যায় ও বোতাম কাজ করে কি না।"""
    def note(): return "".join(re.findall(r"NotificationRecord\(.*?pkg=com\.sobuj\.smartsur.*?(?=NotificationRecord\(|\Z)", sh("dumpsys", "notification", "--noredact"), re.S)[:1])
    def key(k): sh("cmd", "media_session", "dispatch", k); time.sleep(1.5)
    def title():
        m = re.search(r"SmartSur.*?description=([^,\n]*)", sh("dumpsys", "media_session"), re.S); return m.group(1) if m else ""
    # চলার সময় দাগটা নড়ে বলে পর্দা পড়া যায় না; তাই থামিয়ে জায়গা মেপে নেওয়া
    def spots():
        key("pause"); out = {}
        for n in dump():
            for t in (n.get("content-desc"), n.get("text")):
                if t: out[t] = center(n)
        return out
    def at(o, *names):
        p = next((o[k] for k in names if k in o), None)
        if p is None: results.append("FAIL  পাওয়া যায়নি: " + names[0]); return
        awake = "mWakefulness=Awake" in sh("dumpsys", "power")
        if not awake: sh("input", "keyevent", "224"); time.sleep(1.5)
        sh("input", "tap", str(p[0]), str(p[1])); time.sleep(2); results.append(f"info  চাপ {names[0]}: {p} চলছে={playing()} {title()} | " + " ".join(re.findall(r"SmartSurCb: (\S+)", sh("logcat", "-d", "-s", "SmartSurCb"))[-4:]))
    PLAY, NEXT, LIKE, SHUT = ("চালান", "Play"), ("পরের", "Next track", "Next"), ("পছন্দ",), ("বন্ধ করুন",)
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8); menu("ফোনের গান"); tap("Blue Morning", 4)
    r = note(); check("নোটিফিকেশন আছে", "MediaStyle" in r)
    imp = re.search(r"importance=(\d)", r); check("নীরব দলে পড়ে না", bool(imp) and imp.group(1) == "3", imp.group(1) if imp else ""); check("লক স্ক্রিনে পুরোটা দেখাতে বলা", "vis=PUBLIC" in r)
    sh("cmd", "statusbar", "expand-notifications"); time.sleep(2.5); o = spots(); shot("N1_panel"); check("প্যানেলে গানের নাম", "Blue Morning" in o)
    at(o, *PLAY); check("প্যানেল থেকে চলে", playing()); at(o, *PLAY); check("প্যানেল থেকে থামে", not playing())
    was = title(); at(o, *NEXT); check("প্যানেল থেকে পরের গান", title() != was, title()); sh("cmd", "statusbar", "collapse"); time.sleep(1)
    # PIN দিয়ে সত্যিকারের লক; সবচেয়ে কড়া অবস্থা: নীরব নোটিফিকেশন লুকানো
    sh("locksettings", "set-pin", "1234"); sh("settings", "put", "secure", "lock_screen_show_notifications", "1"); sh("settings", "put", "secure", "lock_screen_show_silent_notifications", "0")
    sh("settings", "put", "secure", "media_controls_lock_screen", "1")
    if not playing(): key("play")
    sh("input", "keyevent", "223"); time.sleep(3); check("পর্দা বন্ধে গান চলে", playing()); sh("input", "keyevent", "224"); time.sleep(3)
    check("ফোন সত্যিই লক", "true" in sh("dumpsys window | grep -m1 -E 'mShowingLockscreen|isKeyguardShowing|showing=|mDreamingLockscreen'") or "deviceLocked=1" in sh("dumpsys", "trust"))
    o = spots(); shot("N2_lock"); check("লক স্ক্রিনে গানের নাম", title() in o and bool(title()), title() + " / " + str(list(o))[:200])
    at(o, *PLAY); check("লক স্ক্রিন থেকে চলে", playing()); at(o, *PLAY); check("লক স্ক্রিন থেকে থামে", not playing())
    was = title(); at(o, *NEXT); check("লক স্ক্রিন থেকে পরের গান", title() != was, title())
    o = spots(); at(o, *LIKE); o = spots(); shot("N4_lock_like"); check("লক স্ক্রিন থেকে পছন্দ", "পছন্দ থেকে সরান" in o)
    sh("locksettings", "clear", "--old", "1234"); time.sleep(1); sh("wm", "dismiss-keyguard"); time.sleep(2); sh("input", "keyevent", "3"); time.sleep(1)
    sh("cmd", "statusbar", "expand-notifications"); time.sleep(2.5); o = spots(); shot("N5_paused"); at(o, *SHUT); check("বন্ধ করলে সরে যায়", "MediaStyle" not in note()); sh("cmd", "statusbar", "collapse")
    # থামা অবস্থায় সোয়াইপ করে সরালে গান যেন আবার না বাজে
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(3); menu("ফোনের গান"); tap("Blue Morning", 4); key("pause"); check("সোয়াইপের আগে থামা", not playing())
    sh("cmd", "statusbar", "expand-notifications"); time.sleep(2.5); o = spots()
    p = o.get(title()); w = int(re.findall(r"\d+", sh("wm", "size"))[0])
    if p is None: results.append("FAIL  সোয়াইপ: নোটিফিকেশনে গানের নাম পাওয়া যায়নি")
    else:
        sh("input", "swipe", str(int(w * .2)), str(p[1]), str(w - 5), str(p[1]), "200"); time.sleep(3); shot("N6_swiped")
        check("সোয়াইপ করলে গান বাজে না", not playing())
        results.append("info  সোয়াইপের পরে নোটিফিকেশন " + ("আছে" if "MediaStyle" in note() else "সরে গেছে"))
    sh("cmd", "statusbar", "collapse")

def switch():
    """YouTube-এর পরে ফোনের গান: নোটিফিকেশনের নাম, চিহ্ন ও বোতাম ফোনের গানেরই কি না।"""
    def note(): return "".join(re.findall(r"NotificationRecord\(.*?pkg=com\.sobuj\.smartsur.*?(?=NotificationRecord\(|\Z)", sh("dumpsys", "notification", "--noredact"), re.S)[:1])
    def state(want_title, want_action, name):
        n = note(); acts = re.findall(r'\[\d\] "([^"]*)"', n)
        t = re.search(r"android\.title=\w+ \(([^)]*)", n)
        check(name, want_title in (t.group(1) if t else "") and want_action in acts, f"{t.group(1) if t else '-'} {acts}")
    def key(k): sh("cmd", "media_session", "dispatch", k); time.sleep(2.5)
    def sounding():
        m = re.search(r"userId=(\d+)|appId=(\d+)", sh("dumpsys", "package", PKG)); u = next(g for g in m.groups() if g)
        return bool(re.search(rf"u/pid:{u}/\d+ .*?state:started", sh("dumpsys", "audio")))
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(15)
    tap("সব চালান", 12); shot("S1_video")
    back(); time.sleep(1); menu("ফোনের গান"); tap("গান", 2)
    n = find("Blue Morning"); x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(5)
    check("ফোনের গান বাজছে", sounding())
    state("Blue Morning", "থামান", "চলার সময় থামান বোতাম"); sh("cmd", "statusbar", "expand-notifications"); time.sleep(2); shot("S2_panel"); sh("cmd", "statusbar", "collapse")
    key("pause"); check("নোটিফিকেশন থেকে থামে", not sounding()); state("Blue Morning", "চালান", "থামলে চালান বোতাম")
    key("play"); check("নোটিফিকেশন থেকে চলে", sounding()); state("Blue Morning", "থামান", "আবার চললে থামান বোতাম")
    for _ in range(4): sh("cmd", "media_session", "dispatch", "next")   # দ্রুত কয়েকবার
    time.sleep(4); m = re.search(r"SmartSur.*?description=([^,\n]*)", sh("dumpsys", "media_session"), re.S)
    check("দ্রুত বদলালেও গান বাজে", sounding()); state(m.group(1) if m else "?", "থামান", "দ্রুত বদলালে শেষ গানের নাম")

def playlist_node():
    return next((x for x in nodes() if x.get("text", "").startswith("প্লেলিস্ট •")), None)

def suggest():
    """গান বাজলে প্লেয়ারেই সাজেশন, আর প্লেলিস্টের ট্যাব।"""
    def rows(): return [n.get("text") for n in dump()]
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(12)
    if find("সব চালান") is None: sh("input", "swipe", "500", "1500", "500", "900"); time.sleep(1)
    tap("সব চালান", 14); shot("G1_player"); check("প্লেয়ারে সাজেশন দেখা যায়", "আরও শুনতে পারেন" in rows())
    n = find("আরও শুনতে পারেন"); y = center(n)[1] + 150 if n is not None else 2000
    before = [x.get("text") for x in dump()]
    sh("input", "tap", "300", str(y)); time.sleep(6); shot("G2_tapped"); check("সাজেশনে চাপলে সেটা চলে", rows() != before)
    tap("সাজেশন", 6); shot("G3_songs"); tap("প্লেলিস্ট", 8, True); shot("G4_playlists")
    n = playlist_node(); check("প্লেলিস্টের সাজেশন", n is not None)
    if n is not None:
        x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(8); shot("G5_open"); check("প্লেলিস্ট খোলে", find("প্লেলিস্ট জমা রাখুন") is not None); back()
    menu("ফোনের গান"); tabs_start(); time.sleep(1); tap("গান", 2); tap("Blue Morning", 4); tap("player খুলুন", 2, True); tap("সাজেশন", 2, True); shot("G6_phone"); check("ফোনের গানের সাজেশন", find("এর কাছাকাছি গান") is not None)

def autoplay():
    """তালিকা শেষ হলে সাজেশন থেকে চলা; সুইচ বন্ধ থাকলে থামা।"""
    def title():
        m = re.search(r"SmartSur.*?description=([^,\n]*)", sh("dumpsys", "media_session"), re.S); return m.group(1) if m else ""
    def last_song():
        menu("ফোনের গান"); tabs_start(); time.sleep(1); tap("শিল্পী", 2); tap("Test Tone", 2); rows = [n for n in nodes() if n.get("text") in ("Blue Morning", "Night Drive")]
        x, y = center(max(rows, key=lambda n: center(n)[1])); sh("input", "tap", str(x), str(y)); time.sleep(3)
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(10)
    last_song(); was = title(); dur = 200
    sh("cmd", "media_session", "dispatch", "next"); time.sleep(3)
    check("ফোনের তালিকা শেষে সাজেশন চলে", playing() and title() != was, f"{was} → {title()}"); shot("H1_phone")
    back(); menu("সেটিংস"); time.sleep(1)
    for _ in range(5):
        if any(n.get("content-desc") == "সাজেশন নিজে চলবে" for n in dump()): break
        sh("input", "swipe", "500", "1500", "500", "1000", "400"); time.sleep(1)
    tap("সাজেশন নিজে চলবে"); shot("H2_setting")
    last_song(); sh("cmd", "media_session", "dispatch", "next"); time.sleep(3); check("সুইচ বন্ধে তালিকা শেষে থামে", not playing(), title())
    back(); menu("সেটিংস"); time.sleep(1)
    for _ in range(4):
        if any(n.get("content-desc") == "সাজেশন নিজে চলবে" for n in dump()): break
        sh("input", "swipe", "500", "1500", "500", "1000"); time.sleep(1)
    tap("সাজেশন নিজে চলবে"); shot("H2b_setting_on")
    menu("হোম"); time.sleep(2)
    if find("সব চালান") is None: sh("input", "swipe", "500", "1500", "500", "900"); time.sleep(1)
    tap("সব চালান", 12); tap("ভিডিও পছন্দ", 2); back(); time.sleep(1); menu("পছন্দ")   # পছন্দে একটাই গান, তাই তালিকাও এক গানের
    r = [n for n in dump() if n.get("content-desc") == "আরও অপশন"]; check("পছন্দে এক গান", len(r) == 1, str(len(r)))
    x, y = center(r[0]); sh("input", "tap", "400", str(y)); time.sleep(12)
    num = lambda: next((n.get("text") for n in dump() if re.fullmatch(r"[০-৯]+ / [০-৯]+", n.get("text", ""))), "")
    tap("এরপর", 2); a = num(); shot("H3_last"); back(); time.sleep(1); tap("পরের ভিডিও", 6); tap("এরপর", 2); b = num(); shot("H4_more")
    check("YouTube তালিকা শেষে সাজেশন চলে", a == "১ / ১" and b.startswith("২ / "), f"{a} → {b}")

def search():
    """সার্চ অফিসিয়াল পথে আসে, আর একই খোঁজা দ্বিতীয়বার ফোনের জমা থেকে।"""
    def go(q):
        tap("খুঁজুন", 2); sh("input", "text", q); sh("input", "keyevent", "66"); time.sleep(9)
        return [n.get("text") for n in dump() if "ভিউ" in n.get("text", "") or "YouTube Music" in n.get("text", "")]
    def files(): return sh("run-as", PKG, "ls", "cache").count("yt_")
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(14)
    a = go("tui%samar%smon"); shot("Q1"); check("সার্চের ফল", len(a) > 3, str(len(a))); check("ফল YouTube-এর নিজের (ভিউসহ)", bool(a) and all("ভিউ" in x for x in a), str(a[:3]))
    sh("input", "keyevent", "4"); sh("input", "keyevent", "4"); time.sleep(2); n = files()
    b = go("Tui%s%samar%smon"); shot("Q2"); check("একই খোঁজা আবার করলে জমা থেকে আসে", b == a and files() == n, f"{n} → {files()}")

def sources():
    """চলতি গানের উৎস অনুযায়ী প্লেলিস্ট পাতায় কোনটা দেখায়।"""
    def lists(name, phone, yt):
        menu("প্লেলিস্ট"); time.sleep(1); t = [n.get("text") for n in dump()]; shot(name)
        check(name + " ফোনের প্লেলিস্ট " + ("আছে" if phone else "লুকানো"), ("PhoneMix" in t) == phone)
        check(name + " YouTube প্লেলিস্ট " + ("আছে" if yt else "লুকানো"), ("YouTube থেকে জমা রাখা" in t) == yt)
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(12)
    menu("আবিষ্কার"); n = None
    for k in range(6):
        time.sleep(4); n = playlist_node()
        if n is not None: break
        if k == 2: sh("input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
    shot("P0_discover"); check("জমা রাখার প্লেলিস্ট পাওয়া", n is not None)
    if n is not None:
        x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(8); tap("প্লেলিস্ট জমা রাখুন", 2); shot("P0_saved"); back()
    menu("ফোনের গান"); tap("গান", 2); n = find("Blue Morning"); x, y = center(n)
    m = min((q for q in nodes() if q.get("content-desc", "").startswith("আরও অপশন")), key=lambda q: abs(center(q)[1] - y), default=None)
    if m is None: check("গানের মেনু বোতাম", False); return
    x2, y2 = center(m); sh("input", "tap", str(x2), str(y2)); time.sleep(1.5); tap("প্লেলিস্টে যোগ"); tap("নতুন প্লেলিস্ট"); sh("input", "text", "PhoneMix"); time.sleep(1); tap("বানান", 2)
    lists("P1_nothing", True, True)
    menu("ফোনের গান"); tap("গান", 2); tap("Blue Morning", 4); lists("P2_phone", True, False)
    menu("হোম"); time.sleep(3)
    if find("সব চালান") is None: sh("input", "swipe", "500", "600", "500", "1800"); time.sleep(1)
    if find("সব চালান") is None: sh("input", "swipe", "500", "1500", "500", "900"); time.sleep(1)
    tap("সব চালান", 10); back(); time.sleep(1); lists("P3_youtube", False, True)
    tap("ভিডিও বন্ধ করুন", 2); tap("গান বন্ধ করুন", 2) if find("গান বন্ধ করুন") is not None else None
    lists("P4_closed", True, True)

def perf():
    """তালিকা ও হোম সরানো আর পাতা বদলানোর সময় মূল thread-এর কাজ মাপা (আঁকার GPU সময় emulator-এ অর্থহীন)।"""
    sh("sh", "-c", "'cd /sdcard/Music; for i in $(seq 1 60); do for f in t1 t2 t3 t4; do [ -f $f.mp3 ] && cp $f.mp3 p_${i}_$f.mp3; done; done; content call --uri content://media --method scan_volume --arg external_primary'")
    time.sleep(12)
    def frames(what, act, times):
        out = []
        for _ in range(times):
            sh("dumpsys", "gfxinfo", PKG, "reset"); act()
            head = None
            for l in sh("dumpsys", "gfxinfo", PKG, "framestats").splitlines():
                c = l.strip().split(",")
                if c[0] == "Flags": head = c
                elif head and len(c) >= len(head) - 1 and c[0].isdigit():
                    v = dict(zip(head, c))
                    try: out.append((int(v["SyncQueued"]) - int(v["HandleInputStart"])) / 1e6)
                    except (KeyError, ValueError): pass
        out = sorted(x for x in out if 0 < x < 5000)
        if out: results.append(f"info  PERF {what}: {len(out)} frame, মাঝারি {out[len(out)//2]:.1f} ms, ৯০% {out[int(len(out)*.9)]:.1f} ms, সবচেয়ে বেশি {out[-1]:.0f} ms, মোট {sum(out):.0f} ms")
        else: results.append(f"FAIL  PERF {what}: মাপা যায়নি")
    ts = []
    for _ in range(9):
        sh("am", "force-stop", PKG); time.sleep(1.5); r = sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); ts += [int(v) for v in re.findall(r"TotalTime: (\d+)", r)]; time.sleep(5)
    laps = {}
    for k, v in re.findall(r"SmartSurPerf: (\w+)=(\d+)", sh("logcat", "-d", "-s", "SmartSurPerf")): laps.setdefault(k, []).append(int(v))
    results.append("info  PERF ধাপ: " + ", ".join(f"{k} {sorted(v)[len(v)//2]}" for k, v in laps.items()))
    results.append(f"info  PERF খোলার সময়: মাঝারি {sorted(ts)[len(ts)//2]} ms, সব {ts}"); time.sleep(6)
    fling = lambda a, b: (sh("input", "swipe", "540", str(a), "540", str(b), "120"), time.sleep(1.1))
    frames("হোম সরানো", lambda: (fling(1700, 500), fling(1700, 500), fling(500, 1700), fling(500, 1700)), 3)
    menu("ফোনের গান"); time.sleep(2)
    frames("গানের তালিকা", lambda: (fling(1800, 400), fling(1800, 400), fling(400, 1800), fling(400, 1800)), 3)
    spots = {t: center(find(t, True)) for t in ("হোম", "বাছাই", "আবিষ্কার", "অ্যাকাউন্ট")}
    def go(t):
        sh("input", "tap", *map(str, spots[t])); time.sleep(2)
    for t in spots: go(t)
    frames("পাতা বদল", lambda: [go(t) for t in ("হোম", "বাছাই", "আবিষ্কার", "অ্যাকাউন্ট")], 3)

def position():
    m = re.search(r"SmartSur.*?state=PlaybackState \{.*?position=(\d+)", sh("dumpsys", "media_session"), re.S)
    return int(m.group(1)) if m else 0

def extras():
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
    tap("মেনু"); tap("ফোনের গান", 2, True); tap("গান"); tap("Blue Morning", 4)
    tap("player খুলুন", 2); shot("X1_player"); tap("তালিকা খুলুন", 1.5)
    before = sum(1 for n in nodes() if n.get("content-desc") == "queue থেকে সরান")
    tap("queue থেকে সরান", .2); shot("X2_removed")
    check("সরানোর পর ফেরান বোতাম", find("ফেরান") is not None)
    tap("queue থেকে সরান", .2); tap("ফেরান", 1.5); shot("X3_undone")
    after = sum(1 for n in nodes() if n.get("content-desc") == "queue থেকে সরান")
    check("ফেরান চাপলে গান ফেরে", after == before - 1, f"{before} → {after}")
    back(); back()
    time.sleep(20); sh("cmd", "media_session", "dispatch", "pause"); time.sleep(2)
    stopped = position()
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
    shot("X4_home")
    check("হোমে শোনা চালিয়ে যান", find("শোনা চালিয়ে যান") is not None)
    tap("শোনা চালিয়ে যান", 2)
    sh("cmd", "media_session", "dispatch", "pause"); time.sleep(1)
    now = position()
    check("থামার জায়গা থেকে চলে", stopped > 10000 and now >= stopped - 1500, f"{stopped} → {now}")
    sh("cmd", "media_session", "dispatch", "play"); time.sleep(2)
    tap("player খুলুন", 2, True); shot("X5_resumed")
    tap("Sleep timer", 1.5)
    bars = [n for n in nodes() if n.get("class", "").endswith("SeekBar")]
    if bars:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", bars[-1].get("bounds")))
        sh("input", "tap", str(x1 + 30), str((y1 + y2) // 2)); time.sleep(1)
    shot("X6_sleep"); tap("শুরু", 1)
    time.sleep(80)
    check("sleep timer শেষে থামে", not playing()); shot("X7_slept")

def premium():
    """নতুন চেহারার ছবি, তারপর মূল কাজগুলো যাচাই।"""
    def start(wait=12):
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(wait)
    start(); menu("ফোনের গান"); time.sleep(2); shot("P03_library")
    for t in ["Blue Morning", "Night Drive", "Slow River"]:
        tap(t, 2)
    shot("P04_library_playing")
    tap("player খুলুন", 2, True); shot("P05_player")
    tap("তালিকা খুলুন", 2); shot("P06_queue"); back(); back()
    tap("শিল্পী", 2); n = find("পরীক্ষা শিল্পী")
    if n is not None:
        x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(3); shot("P07_mix"); back()
    menu("হোম"); start(); shot("P01_home")
    sh("input", "swipe", "500", "1800", "500", "700"); time.sleep(2); shot("P02_home_more")
    menu("আবিষ্কার"); time.sleep(5); shot("P08_explore")
    menu("বাছাই"); time.sleep(6); shot("P09_taste")
    tap("খুঁজুন"); time.sleep(2); shot("P10_search"); back(); back()
    menu("সেটিংস"); time.sleep(2); shot("P11_settings")
    tap("মেনু") if find("মেনু") is not None else None
    sh("am", "force-stop", PKG); start(8); lang("মেনু", "সেটিংস", "English"); start(); shot("P12_home_en")
    menu("Library"); time.sleep(2); tap("Blue Morning", 3); tap("Open player", 2, True); shot("P13_player_en"); back()
    lang("Menu", "Settings", "বাংলা")
    start(); n = find("ঝটপট বাছাই")
    if n is None:
        sh("input", "swipe", "500", "1900", "500", "500"); time.sleep(2); n = find("ঝটপট বাছাই")
    if n is not None:
        size = re.findall(r"\d+", sh("wm", "size")); w, h = int(size[0]), int(size[1])
        sh("input", "tap", str(w // 4), str(center(n)[1] + int(h * .05))); time.sleep(14); shot("M01_online_player")
        check("অনলাইন গানের player", find("পরের ভিডিও") is not None)
        tap("ভিডিওর মেনু", 2); shot("M02_online_menu"); back()
        tap("ভিডিওর তালিকা", 2); shot("M03_online_queue"); check("অনলাইন তালিকা ওঠে", find("queue থেকে সরান") is not None); back()
        tap("ছোট করুন", 2); tap("ভিডিও বন্ধ করুন", 2)
    start(); menu("সেটিংস")
    for _ in range(4): sh("input", "swipe", "500", "1900", "500", "300"); time.sleep(.8)
    tap("ক্লাউড ব্যাকআপ", 4); shot("M04_backup"); back()
    start(); tap("খুঁজুন", 2); shot("M05_search"); sh("input", "text", "lofi"); time.sleep(2); shot("M06_suggest")
    tap("প্লেলিস্ট", 8, True); shot("M07_playlists")
    n = next((x for x in nodes() if x.get("text", "").startswith("প্লেলিস্ট •")), None)
    if n is not None: x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(8); shot("M08_yt_playlist")
    start(); menu("প্লেলিস্ট"); shot("M09_my_playlists")
    start(); tap("মেনু"); tap("আমার YouTube", 3, True); shot("M10_signin")
    start(8); look(); start(8); smooth(); start(8); back_test()

def cover():
    """ব্যবহারকারীর ফোনের মাপে দুই player।"""
    sh("wm", "size", "1180x2576"); sh("wm", "density", "480")
    def start(wait=12):
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(wait)
    start(); n = find("ঝটপট বাছাই")
    if n is None:
        sh("input", "swipe", "500", "1900", "500", "500"); time.sleep(2); n = find("ঝটপট বাছাই")
    if n is not None:
        sh("input", "tap", "300", str(center(n)[1] + 130)); time.sleep(14); shot("C1_online")
        check("অনলাইন গানের player", find("পরের ভিডিও") is not None)
        tap("ভিডিওর তালিকা", 2); check("অনলাইন তালিকা ওঠে", find("queue থেকে সরান") is not None); back()
        tap("ছোট করুন", 2); tap("ভিডিও বন্ধ করুন", 2)
    start(8); menu("ফোনের গান"); tap("Blue Morning", 3); tap("player খুলুন", 2, True); shot("C2_phone")

def taste():
    """বাছাই পাতা, অ্যাকাউন্ট পাতা, sign in ছাড়া like আটকানো আর অ্যাকাউন্টে জমা (পরীক্ষার server)।"""
    import json, sqlite3
    def row(email="me@test.com"):
        r = sqlite3.connect("/tmp/backup.db").execute("SELECT data_json FROM backups JOIN users ON users.id = user_id WHERE email = ?", (email,)).fetchone()
        return json.loads(r[0]) if r else {}
    def start(wait=10):
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(wait)
    def down(): sh("input", "swipe", "500", "1700", "500", "700", "500"); time.sleep(1.5)
    def fill(*vals):
        for i, v in enumerate(vals):
            f = [n for n in nodes() if n.get("class") == "android.widget.EditText"]
            x, y = center(f[i]); sh("input", "tap", str(x), str(y)); time.sleep(1); sh("input", "text", v); time.sleep(.5)
            if "mInputShown=true" in sh("dumpsys", "input_method"): back()
    start(14); shot("T1_home_before")
    check("নিচের বারে Radio নেই", find("রেডিও") is None and find("বাছাই") is not None and find("অ্যাকাউন্ট") is not None)
    def reach(s, n=10):
        for _ in range(n):
            x = find(s)
            if x is not None and center(x)[1] < 1950: return True
            down()
        return False
    tap("অ্যাকাউন্ট", 4, True); shot("U1_account_empty")
    tap("শিল্পী যোগ করুন", 14); shot("U2_chooser")
    def faces(): return [n.get("content-desc") for n in nodes() if n.get("content-desc") and n.get("clickable") == "true"]
    before = faces(); tap("Arijit Singh", 14); shot("U3_picked"); after = faces()
    new = [x for x in after if x not in before]
    check("বাছতেই মিলের নতুন শিল্পী আসে", len(new) > 0, str(new))
    reach("Habib Wahid"); tap("Habib Wahid", 8)
    tap("খুঁজুন", 1); sh("input", "text", "Warfaze"); time.sleep(8); shot("U5_search")
    n = next((x for x in nodes() if x.get("content-desc") == "Warfaze"), None)
    check("খোঁজায় শিল্পী আসে", n is not None)
    if n is not None: x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(1.5)
    if "mInputShown=true" in sh("dumpsys", "input_method"): back()
    tap("হয়ে গেছে", 0.6, True); shot("U6_great"); time.sleep(1.5); shot("U7_finding"); time.sleep(12); shot("U8_home")
    check("ডেইলি মিক্স আসে", find("ডেইলি মিক্স ১") is not None and find("আপনার টপ মিক্স") is not None)
    reach("আপনার পছন্দে", 3); time.sleep(3); shot("U9_home2"); down(); shot("U10_home3")
    start(14); tap("ডেইলি মিক্স ১", 20); shot("U11_mix"); check("মিক্স খোলে", song_rows())
    back(); tap("অ্যাকাউন্ট", 5, True); shot("U12_account_artists"); check("অ্যাকাউন্টে বাছা শিল্পী", find("Arijit Singh") is not None and find("Habib Wahid") is not None)
    tap("Arijit Singh", 20); shot("U13_artist"); check("শিল্পীর গান খোলে", song_rows())
    back(); tap("বাছাই", 10, True); shot("U14_taste_tab")
    reach("রোমান্টিক"); tap("রোমান্টিক"); reach("প্লেলিস্ট রাখুন")
    if find("প্লেলিস্ট রাখুন") is not None:
        tap("প্লেলিস্ট রাখুন"); check("sign in ছাড়া প্লেলিস্ট রাখা যায় না", find("অ্যাকাউন্টে sign in করুন") is not None); tap("পরে")
    start(); tap("অ্যাকাউন্ট", 3, True); shot("T8_account_signed_out"); check("অ্যাকাউন্ট পাতা", find("Sign in বা নতুন অ্যাকাউন্ট") is not None)
    reach("ফোনের গান"); tap("ফোনের গান", 3); shot("T9_phone_songs"); tap("Night Drive", 3); tap("player খুলুন", 2, True); tap("পছন্দ", 2)
    check("sign in ছাড়া like দেওয়া যায় না", find("অ্যাকাউন্টে sign in করুন") is not None); shot("T10_like_needs_signin")
    tap("Sign in", 4, True); tap("New here? Create an account") if find("New here? Create an account") is not None else tap("নতুন? অ্যাকাউন্ট খুলুন")
    fill("me@test.com", "first-pass-1")
    tap("Create my account", 5) if find("Create my account") is not None else tap("অ্যাকাউন্ট খুলুন", 5)
    tap("I saved it", 5) if find("I saved it") is not None else tap("লিখে রেখেছি", 5)
    shot("T11_signed_up"); back(); time.sleep(10); shot("T12_after_signin")
    o = row(); check("আটকানো like পরে বসে ও server-এ যায়", len(o.get("fav", [])) == 1, str(o.get("fav")))
    check("বাছাই অ্যাকাউন্টে জমা", "Arijit Singh" in o.get("taste_artists", []) and len(o.get("taste_cats", [])) == 1, str(o.get("taste_artists")) + str(o.get("taste_cats")))
    start(); tap("অ্যাকাউন্ট", 3, True); shot("T13_account_signed_in"); check("ইমেইল দেখায়", find("me@test.com") is not None)
    reach("ফোনের গান"); tap("ফোনের গান", 3); tap("Blue Morning", 3); tap("player খুলুন", 2, True); tap("পছন্দ", 8)
    check("নতুন like সঙ্গে সঙ্গে server-এ", len(row().get("fav", [])) == 2, str(row().get("fav")))
    sh("pm", "clear", PKG); sh("pm", "grant", PKG, "android.permission.READ_MEDIA_AUDIO"); sh("pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    start(); lang("Menu", "Settings", "বাংলা"); start(); tap("অ্যাকাউন্ট", 3, True); tap("Sign in বা নতুন অ্যাকাউন্ট", 4)
    fill("me@test.com", "first-pass-1"); tap("লগইন করুন", 10, True); back(); time.sleep(6); start(); tap("অ্যাকাউন্ট", 3, True); shot("T14_new_phone")
    check("নতুন ফোনে like ফেরে", find("২টি গান") is not None)
    tap("বাছাই", 10, True); shot("T15_picker_restored"); check("নতুন ফোনে বাছাই ফেরে", find("Arijit Singh") is not None)

    def sign_out():
        tap("অ্যাকাউন্ট", 3, True); tap("অ্যাকাউন্ট সামলান", 4); shot("A0_manage")
        check("দৈনিক/সাপ্তাহিক/মাসিক আর ব্যাকআপ বোতাম নেই", find("সপ্তাহে") is None and find("এখনই ব্যাকআপ") is None)
        reach("লগআউট", 3); tap("লগআউট", 10); back(); time.sleep(3)
    def sign_in(email, new=False):
        tap("অ্যাকাউন্ট", 3, True); tap("Sign in বা নতুন অ্যাকাউন্ট", 4)
        if new: tap("নতুন? অ্যাকাউন্ট খুলুন", 2)
        fill(email, "first-pass-1")
        if new: tap("অ্যাকাউন্ট খুলুন", 6); tap("লিখে রেখেছি", 8)
        else: tap("লগইন করুন", 10, True)
        back(); time.sleep(8)
    # অ্যাকাউন্ট ১ থেকে বেরোনো: ফোনে ওর কিছু থাকবে না
    start(); sign_out(); tap("অ্যাকাউন্ট", 5, True); shot("A1_signed_out")
    check("বেরোলে আগের like ও শিল্পী দেখায় না", find("২টি গান") is None and find("Habib Wahid") is None)
    # অ্যাকাউন্ট ২: খালি থেকে শুরু
    sign_in("two@test.com", True); start(); tap("অ্যাকাউন্ট", 5, True); shot("A2_second_account")
    check("দ্বিতীয় অ্যাকাউন্ট খালি", find("২টি গান") is None and find("Habib Wahid") is None)
    b = row("two@test.com"); check("দ্বিতীয়টার server-এ প্রথমটার কিছু নেই", not b.get("fav") and not b.get("taste_artists") and not b.get("recent"), str({k: b.get(k) for k in ("fav", "taste_artists", "recent")}))
    reach("ফোনের গান"); tap("ফোনের গান", 3); tap("Night Drive", 3); tap("player খুলুন", 2, True); tap("পছন্দ", 12)
    b = row("two@test.com"); check("দ্বিতীয়টার like নিজে থেকে জমা", len(b.get("fav", [])) == 1, str(b.get("fav")))
    check("শোনা গানও নিজে থেকে জমা", len(b.get("recent", [])) >= 1, str(b.get("recent")))
    check("প্রথমটার server-এর তথ্য অক্ষত", len(row().get("fav", [])) == 2 and "Habib Wahid" in row().get("taste_artists", []), str(row().get("fav")))
    # আবার প্রথমটায়
    start(); sign_out(); sign_in("me@test.com"); start(); tap("অ্যাকাউন্ট", 5, True); shot("A3_first_again")
    check("প্রথম অ্যাকাউন্টের like ও শিল্পী ফেরে", find("২টি গান") is not None and find("Habib Wahid") is not None and len(row().get("fav", [])) == 2)
    # অন্য ফোনের বদল (server-এ সরাসরি): একটা like মুছে একটা প্লেলিস্ট যোগ
    db = sqlite3.connect("/tmp/backup.db"); o = row(); o["fav"] = o["fav"][:1]; o["playlists"] = {"Other Phone": []}
    db.execute("UPDATE backups SET data_json = ?, updated_at = updated_at + 5000 WHERE user_id = (SELECT id FROM users WHERE email = ?)", (json.dumps(o), "me@test.com")); db.commit(); db.close()
    start(20); tap("অ্যাকাউন্ট", 5, True); shot("A4_other_phone")
    liked = find("১টি গান") is not None; reach("প্লেলিস্ট")
    check("অন্য ফোনের বদল এখানে আসে", liked and find("১টি তালিকা") is not None)
    o = row(); check("পুরোনোটা দিয়ে server চাপা পড়ে না", len(o.get("fav", [])) == 1 and "Other Phone" in o.get("playlists", {}), str(o.get("fav")) + str(o.get("playlists")))

def glass():
    """কাঁচ চেহারা: সেটিংসে বাছাই, প্রতিটা প্রধান পর্দার ছবি, আর সাধারণের পাশে scroll-এর মাপ।"""
    def start(wait=10):
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(wait)
    def frames(name):
        sh("dumpsys", "gfxinfo", PKG, "reset")
        for _ in range(4):
            sh("input", "swipe", "500", "1600", "500", "600", "300"); time.sleep(.8)
            sh("input", "swipe", "500", "600", "500", "1600", "300"); time.sleep(.8)
        g = sh("dumpsys", "gfxinfo", PKG)
        results.append(f"info  {name}: " + "; ".join(l.strip() for l in g.splitlines()
                       if re.match(r"(Total frames|Janky frames:|50th percentile|90th percentile|95th percentile)", l.strip())))
    def style(choice):
        menu("সেটিংস"); tap("ধরন", 1.5); tap(choice, 5)
    def tour(tag):
        start(14); shot(f"{tag}1_home")
        frames(f"{tag} home scroll")
        menu("আবিষ্কার"); time.sleep(3); shot(f"{tag}2_explore")
        menu("বাছাই"); time.sleep(5); shot(f"{tag}3_taste")
        menu("অ্যাকাউন্ট"); time.sleep(2); shot(f"{tag}4_account")
        menu("সেটিংস"); shot(f"{tag}5_settings"); back()
        tap("মেনু"); shot(f"{tag}6_sheet"); back()
        menu("হোম"); tap("খুঁজুন"); sh("input", "text", "arijit%ssingh"); sh("input", "keyevent", "66"); time.sleep(9); shot(f"{tag}7_search")
        tap("Arijit", 12); shot(f"{tag}8_online_player")
        back(); time.sleep(2); shot(f"{tag}9_mini")
        start(); menu("অ্যাকাউন্ট")
        for _ in range(5):
            if find("ফোনের গান") is not None: break
            sh("input", "swipe", "500", "1600", "500", "700", "400"); time.sleep(1)
        tap("ফোনের গান", 3); shot(f"{tag}10_phone_songs"); tap("Night Drive", 3); shot(f"{tag}11_list_playing")
        tap("player খুলুন", 2, True); shot(f"{tag}12_player")
        tap("তালিকা খুলুন", 2); shot(f"{tag}13_queue")
        start(); tap("খুঁজুন"); sh("input", "text", "arijit%ssingh"); sh("input", "keyevent", "66"); time.sleep(9)
        tap("Arijit", 12); tap("ভিডিওর তালিকা", 3); shot(f"{tag}14_video_queue")
    tour("C")
    start(); style("কাঁচ (Glass)"); shot("G0_chosen")
    tour("G")
    start(); style("সাধারণ"); shot("Z_classic_again")

def kivo():
    """নতুন আইকন আর নড়াচড়া: ছবি আর পর্দার রেকর্ড।"""
    def start(wait=10):
        sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(wait)
    def record(name, acts):
        p = subprocess.Popen(["adb", "shell", "screenrecord", "--bit-rate", "6000000", "--time-limit", "60", f"/sdcard/{name}.mp4"])
        time.sleep(2)
        acts()
        sh("pkill", "-INT", "screenrecord"); p.wait(); time.sleep(2)
        subprocess.run(["adb", "pull", f"/sdcard/{name}.mp4", f"{OUT}/{name}.mp4"])
    def spot(s):
        x, y = center(find(s, True)); return str(x), str(y)
    start(); menu("সেটিংস"); tap("ধরন", 1.5); tap("কাঁচ (Glass)", 5)
    start(14); shot("K1_home")
    home, acct = spot("হোম"), spot("অ্যাকাউন্ট")
    def bar():
        sh("input", "swipe", *home, *acct, "3000"); time.sleep(2)
        sh("input", "swipe", *acct, *home, "3000"); time.sleep(2)
        for s in ("আবিষ্কার", "বাছাই", "অ্যাকাউন্ট", "হোম"): tap(s, 1.5, True)
    record("K_bar", bar)
    p = subprocess.Popen(["adb", "shell", "input", "swipe", *home, *acct, "5000"]); time.sleep(2.2); shot("K2_bar_held"); p.wait()
    menu("আবিষ্কার"); time.sleep(3); shot("K3_explore"); menu("বাছাই"); time.sleep(3); shot("K4_taste")
    menu("অ্যাকাউন্ট"); time.sleep(2); shot("K5_account"); menu("সেটিংস"); shot("K6_settings"); back()
    tap("মেনু", 2); shot("K7_sheet"); back()
    menu("অ্যাকাউন্ট")
    for _ in range(5):
        if find("ফোনের গান") is not None: break
        sh("input", "swipe", "500", "1600", "500", "700", "400"); time.sleep(1)
    tap("ফোনের গান", 3); shot("K8_songs"); tap("Night Drive", 3); shot("K9_mini"); tap("player খুলুন", 3, True); shot("K10_player")
    where = {s: spot(s) for s in ("চালান বা থামান", "পরের গান", "আগের গান", "পছন্দ", "এলোমেলো", "বারবার")}
    def buttons():
        for s in ("চালান বা থামান", "চালান বা থামান", "পরের গান", "আগের গান", "এলোমেলো", "বারবার", "পছন্দ"):
            sh("input", "tap", *where[s]); time.sleep(1.6)
    record("K_player", buttons)
    shot("K11_player_after")

def main():
    if os.environ.get("ONLY") == "kivo":
        sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
        lang("Menu", "Settings", "বাংলা")
        try:
            kivo()
        except Exception as e:
            results.append(f"FAIL  পরীক্ষা মাঝপথে থেমেছে: {e!r}")
        finish(); return
    if os.environ.get("ONLY") == "glass":
        sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
        lang("Menu", "Settings", "বাংলা")
        try:
            glass()
        except Exception as e:
            results.append(f"FAIL  পরীক্ষা মাঝপথে থেমেছে: {e!r}")
        finish(); return
    if os.environ.get("ONLY") == "taste":
        sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
        lang("Menu", "Settings", "বাংলা")
        try:
            taste()
        finally:
            print(open("/tmp/server.log").read())
        finish(); return
    if os.environ.get("ONLY") == "language":
        language(); finish(); return
    if os.environ.get("ONLY") == "backup":
        backup(); print(open("/tmp/server.log").read()); finish(); return
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
    lang("Menu", "Settings", "বাংলা"); sh("am", "force-stop", PKG)
    if os.environ.get("ONLY") == "premium":
        premium(); finish(); return
    if os.environ.get("ONLY") == "cover":
        cover(); finish(); return
    if os.environ.get("ONLY") == "search":
        search(); finish(); return
    if os.environ.get("ONLY") == "autoplay":
        autoplay(); finish(); return
    if os.environ.get("ONLY") == "suggest":
        suggest(); finish(); return
    if os.environ.get("ONLY") == "sources":
        sources(); finish(); return
    if os.environ.get("ONLY") == "switch":
        switch(); finish(); return
    if os.environ.get("ONLY") == "extras":
        extras(); finish(); return
    if os.environ.get("ONLY") == "perf":
        perf(); finish(); return
    if os.environ.get("ONLY") == "smooth":
        smooth(); smooth_video(); finish(); return
    if os.environ.get("ONLY") == "back":
        back_test(); finish(); return
    if os.environ.get("ONLY") == "youtube":
        video_info(); finish(); return
    if os.environ.get("ONLY") == "look":
        look(); finish(); return
    if os.environ.get("ONLY") == "notif":
        notif(); finish(); return
    if os.environ.get("ONLY") == "home":
        home_used(); finish(); return
    if os.environ.get("ONLY") == "signin":
        signin(); finish(); return
    everything()

def everything():
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(12)
    shot("00_home"); check("হোমে স্পিড ডায়াল", find("স্পিড ডায়াল") is not None)
    for i in range(4):
        sh("input", "swipe", "500", "1700", "500", "500"); time.sleep(1.2); shot(f"00_home_{i}")
    tap("রেডিও", 4, True); back(); check("Back-এ হোমে ফেরে, আগের জায়গায়", find("হোম") is not None and find("স্পিড ডায়াল") is None); tap("হোম", 2, True); check("হোম আবার চাপলে ওপরে", find("স্পিড ডায়াল") is not None)
    menu("ফোনের গান"); tabs_start(True); time.sleep(1); tap("আপনার জন্য", 2); shot("00_for_you"); tap("আজকের মিক্স", 2); shot("00_mix"); check("মিক্সের গান", find("Night Drive") is not None); back()
    menu("আবিষ্কার"); time.sleep(6); shot("01_discover")
    sh("input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
    check("হোমে YouTube প্লেলিস্ট", playlist_node() is not None)
    tap("বাংলাদেশ", 6)
    check("আবিষ্কার পাতায় YouTube তালিকা", song_rows())
    tap("মেনু"); shot("02_menu"); back()
    tap("মেনু"); tap("ফোনের গান", 2, True); tabs_start(); time.sleep(1); tap("গান"); shot("03_songs")
    check("কল রেকর্ডিং লুকানো", find("+8801700000000_20260912_152008") is None)
    tap("অ্যালবাম"); shot("04_albums")
    tap("শিল্পী"); shot("05_artists")
    tap("ফোল্ডার"); shot("06_folders")
    tabs_start(); time.sleep(1); tap("গান"); tap("Blue Morning", 4)
    check("গান বাজছে", playing())
    shot("07_mini")
    tap("player খুলুন", 2); shot("08_now")
    tap("পরের গান", 2, True); check("পরের গান বাজছে", playing() and find("Evening Loop") is not None)
    tap("পছন্দ", 1.5, True); tap("এলোমেলো", 1.5, True); shot("09_now_shuffle_fav")
    tap("তালিকা খুলুন", 1.5); shot("09b_queue"); n = find("queue থেকে সরান")
    size = re.findall(r"\d+", sh("wm", "size"))
    w, h = int(size[0]), int(size[1])
    before = [x.get("text") for x in nodes()]
    sh("input", "draganddrop", str(w - 70), str(int(h * .62)), str(w - 70), str(int(h * .41)), "1500"); time.sleep(1.5)
    after = [x.get("text") for x in nodes()]
    check("queue টেনে সাজানো", before != after); shot("09c_queue_moved"); back(); check("Back-এ শুধু তালিকা নামে", find("তালিকা খুলুন") is not None)
    tap("গানের কথা", 2); shot("09d_lyrics"); back()
    tap("Sleep timer"); shot("10_sleep"); tap("১৫ মিনিট"); tap("শুরু")
    tap("গতি ও পিচ"); tap("1.25×"); shot("11_speed"); check("1.25× গতিতে বাজছে", playing()); tap("স্বাভাবিকে ফেরান"); back()
    tap("আরও"); shot("12_player_menu"); tap("ইকুয়ালাইজার"); tap("Rock"); shot("13_equalizer"); back()
    sh("input", "keyevent", "3"); time.sleep(4)
    check("অ্যাপ আড়ালে গেলেও বাজছে", playing())
    sh("cmd", "statusbar", "expand-notifications"); time.sleep(2); shot("14_notification")
    sh("cmd", "statusbar", "collapse"); time.sleep(1)
    sh("am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(2); back()
    menu("পছন্দ"); shot("15_favorites")
    menu("প্লেলিস্ট"); tap("নতুন প্লেলিস্ট"); sh("input", "text", "Tour"); time.sleep(1); shot("16_new_playlist"); tap("বানান", 2)
    shot("17_playlist_empty"); back()
    menu("আবার শুনুন"); shot("18_history")
    menu("সেটিংস"); shot("19_settings")
    tap("থিম"); tap("হালকা", 3); shot("20_light")
    menu("ফোনের গান"); shot("21_light_songs")
    menu("সেটিংস"); tap("থিম"); tap("গাঢ়", 3)
    library_search()
    tap("খুঁজুন"); sh("input", "text", "blue"); sh("input", "keyevent", "66"); time.sleep(6); shot("23_search_youtube")
    check("YouTube খোঁজা", song_rows())
    back(); sh("input", "keyevent", "111"); shot("23b_after"); menu("আবিষ্কার"); time.sleep(4)
    n = playlist_node()
    if n is not None:
        x, y = center(n); sh("input", "tap", str(x), str(y)); time.sleep(10)
        shot("24_yt_playlist")
        check("প্লেলিস্ট পাতায় গান", find("ভিউ") is not None)
        tap("প্লেলিস্ট জমা রাখুন")
        v = next((x for x in nodes() if "ভিউ" in x.get("text", "")), None)
        if v is not None:
            x, y = center(v); sh("input", "tap", str(x), str(y)); time.sleep(15)
            shot("25_video")
            check("ভিডিও পাতার বোতাম দেখা যাচ্ছে", find("পরের ভিডিও") is not None)
            check("ভিডিও খুললে গান থামে", not playing())
            results.append("info  ভিডিও চলেনি (YouTube bot check হতে পারে)" if find("এই ভিডিও এখানে চলছে না") is not None else "ok    ভিডিওতে ত্রুটি নেই")
            tap("পরের ভিডিও", 6); shot("26_video_next")
            tap("ভিডিও এলোমেলো"); shot("27_video_shuffle")
            back(); time.sleep(2); shot("28_video_mini")
            check("ছোট player আছে", find("ভিডিও বন্ধ করুন") is not None)
            tap("player খুলুন", 2, True); shot("29_video_again")
            check("আবার বড় হয়", find("ছোট করুন") is not None)
            back(); tap("ভিডিও বন্ধ করুন", 2); shot("30_closed")
            check("বন্ধ হয়", find("ভিডিও বন্ধ করুন") is None)
        back()
    menu("প্লেলিস্ট"); shot("31_playlists_saved")
    tap("খুঁজুন"); sh("input", "text", "lofi"); time.sleep(1); tap("প্লেলিস্ট", 7, True); shot("32_search_playlists")
    check("প্লেলিস্ট খোঁজা", playlist_node() is not None)
    sh("cmd", "media_session", "dispatch", "pause")
    sh("am", "force-stop", PKG); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(10); shot("44_home_used")
    seen = False
    for i in range(6):
        seen = find("সব দেখুন: আবার শুনুন") is not None
        if seen:
            break
        sh("input", "swipe", "500", "1500", "500", "900"); time.sleep(1.2)
    check("আবার শুনুন", seen)
    for i in range(5):
        sh("input", "swipe", "500", "1500", "500", "500"); time.sleep(1.2); shot(f"44_home_used_{i}")
    signin()
    finish()

if __name__ == "__main__":
    try:
        main()
    except Exception as e:   # মাঝপথে থামলেও আগের ফল যেন থাকে
        results.append(f"FAIL  পরীক্ষা মাঝপথে থেমেছে: {e!r}")
        finish()
