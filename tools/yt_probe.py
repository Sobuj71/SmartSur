import json, os, urllib.request, urllib.parse
from playwright.sync_api import sync_playwright

PARAM = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
KEY = os.environ.get("YOUTUBE_API_KEY", "")
ORIGIN = "https://com.sobuj.smartsur"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

def note(title, text):
    print("::notice title=%s::%s" % (title, text.replace("%", "%25").replace("\n", "%0A")))

def music(q):
    body = {"context": {"client": {"clientName": "WEB_REMIX", "clientVersion": "1.20241127.01.00", "hl": "en", "gl": "BD"}}, "query": q, "params": PARAM}
    r = urllib.request.Request("https://music.youtube.com/youtubei/v1/search", json.dumps(body).encode(),
        {"Content-Type": "application/json", "User-Agent": UA, "Origin": "https://music.youtube.com", "Referer": "https://music.youtube.com/"})
    d = json.load(urllib.request.urlopen(r, timeout=20))
    out = []
    def walk(o):
        if isinstance(o, dict):
            if "musicResponsiveListItemRenderer" in o:
                x = o["musicResponsiveListItemRenderer"]
                v = x.get("playlistItemData", {}).get("videoId")
                if v:
                    cols = [" ".join(t.get("text", "") for t in c["musicResponsiveListItemFlexColumnRenderer"].get("text", {}).get("runs", [])) for c in x.get("flexColumns", [])]
                    out.append((v, " | ".join(cols)[:80]))
            for y in o.values(): walk(y)
        elif isinstance(o, list):
            for y in o: walk(y)
    walk(d)
    return out

def api(path):
    if not KEY: return {}
    try:
        return json.load(urllib.request.urlopen("https://www.googleapis.com/youtube/v3/" + path + "&key=" + KEY, timeout=20))
    except Exception as e:
        return {"err": str(getattr(e, "code", type(e).__name__))}

def status(v):
    d = api("videos?part=status,contentDetails&id=" + v)
    if not d.get("items"): return "api:" + d.get("err", "none")
    i = d["items"][0]
    return "embeddable=%s region=%s" % (i["status"].get("embeddable"), json.dumps(i["contentDetails"].get("regionRestriction", {}))[:80])

def page_html(v, ORIGIN=ORIGIN):
    return ("<!doctype html><html><head><meta name='referrer' content='strict-origin-when-cross-origin'></head><body style='margin:0'><div id='p'></div><script>"
        "window.log=[];function onYouTubeIframeAPIReady(){window.pl=new YT.Player('p',{width:'640',height:'360',videoId:'%s',"
        "playerVars:{controls:1,rel:0,autoplay:1,playsinline:1,origin:'%s'},events:{onReady:function(){log.push('ready');pl.playVideo()},"
        "onStateChange:function(e){log.push('s'+e.data)},onError:function(e){log.push('ERROR'+e.data)}}})}"
        "</script><script src='https://www.youtube.com/iframe_api'></script></body></html>") % (v, ORIGIN)

with sync_playwright() as p:
    b = p.chromium.launch(channel="chrome", args=["--autoplay-policy=no-user-gesture-required"])
    def play(v, origin=ORIGIN):
        pg = b.new_page()
        pg.route(origin + "/**", lambda route: route.fulfill(status=200, content_type="text/html", body=page_html(v, origin)))
        pg.goto(origin + "/")
        pg.wait_for_timeout(9000)
        log = " ".join(pg.evaluate("window.log"))
        text = ""
        for f in pg.frames:
            if "youtube.com/embed" in f.url:
                try: text = f.evaluate("document.body.innerText")
                except Exception as e: text = type(e).__name__
        pg.close()
        return log + (" [" + " ".join(text.split())[:90] + "]" if text else "")
    lines = []
    for v in ["qhYLX8QWIHQ", "fsiPzT50ZiM", "M7lc1UVf-VE", "jNQXAC9IVRw"]:
        for o in [ORIGIN, "https://example.com", "https://sobuj71.github.io"]:
            lines.append("%s %s :: %s" % (v, o, play(v, o)))
    note("control", "\n".join(lines))
    b.close()
