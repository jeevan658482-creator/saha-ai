"""Disposable local browser smoke test; requires Python Playwright + Chromium."""
from pathlib import Path
from tempfile import TemporaryDirectory
from playwright.sync_api import sync_playwright, expect
import datetime, os, socket, subprocess, time, urllib.request, threading, json
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler, SimpleHTTPRequestHandler
from functools import partial

class Fixture(BaseHTTPRequestHandler):
    def do_POST(self):
        payload=json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        assert self.path=="/v1/chat/completions" and payload["messages"]==[{"role":"user","content":"Explain gravity"}],payload
        body=json.dumps({"choices":[{"message":{"content":"Synthetic fixture <script>alert(1)</script>"},"finish_reason":"stop"}]}).encode()
        self.send_response(200);self.send_header("Content-Type","application/json");self.send_header("Content-Length",str(len(body)));self.end_headers();self.wfile.write(body)
    def log_message(self,*args):pass
fixture=ThreadingHTTPServer(("127.0.0.1",0),Fixture) if os.getenv("SAHA_BROWSER_FIXTURE")=="true" else None
if fixture:threading.Thread(target=fixture.serve_forever,daemon=True).start()

root=Path(__file__).resolve().parents[2]
LATEST_APK='https://github.com/jeevan658482-creator/saha-ai/releases/latest/download/Saha-AI.apk'
static=ThreadingHTTPServer(('127.0.0.1',0),partial(SimpleHTTPRequestHandler,directory=str(root/'web')))
threading.Thread(target=static.serve_forever,daemon=True).start()
with TemporaryDirectory(prefix="saha-web-ui-") as data:
    with socket.socket() as s:
        s.bind(("127.0.0.1",0))
        port=s.getsockname()[1]
    base=f"http://127.0.0.1:{port}"
    env={**os.environ,"SAHA_WEB_PORT":str(port),"SAHA_WEB_ORIGIN":base,"SAHA_WEB_DATA_DIR":data,"SAHA_WEB_ALLOW_SIGNUP":"true","SAHA_WEB_MODE":"self-hosted"}
    if fixture:env.update({"SAHA_WEB_LOCAL_AI":"true","SAHA_WEB_LOCAL_AI_PORT":str(fixture.server_port),"SAHA_WEB_LOCAL_AI_MODEL":"synthetic-fixture"})
    else:env["SAHA_WEB_LOCAL_AI"]="false"
    server=subprocess.Popen(["node",str(root/"server/web-account.mjs")],env=env,stdout=subprocess.DEVNULL)
    try:
        for _ in range(100):
            try:
                with urllib.request.urlopen(base,timeout=0.2):break
            except OSError:time.sleep(0.1)
        else:raise RuntimeError("test server did not start")
        with sync_playwright() as pw:
            browser=pw.chromium.launch(**({"executable_path":os.environ["CHROMIUM_PATH"]} if os.getenv("CHROMIUM_PATH") else {}),args=["--no-sandbox"])
            a=browser.new_context(viewport={"width":1280,"height":900})
            b=browser.new_context(viewport={"width":390,"height":844})
            p=a.new_page();q=b.new_page()
            errors=[]
            for page in (p,q):page.on("pageerror",lambda exc:errors.append(str(exc)))
            def check_install(page):
                requests=[]
                def mocked_apk(route):
                    requests.append(route.request.url)
                    route.fulfill(status=204)
                page.route('**/releases/**',mocked_apk)
                expect(page.get_by_role('link',name='Download official APK')).to_have_count(0)
                page.get_by_role('button',name='Install Android app',exact=True).click()
                dialog=page.get_by_role('dialog',name='Install Saha AI for Android')
                expect(dialog).to_be_visible()
                expect(dialog.get_by_text('Download starts only when you tap',exact=False)).to_be_visible()
                expect(dialog.get_by_text('Android will ask for installation approval.',exact=False)).to_be_visible()
                link=dialog.get_by_role('link',name='Download official APK')
                expect(link).to_have_attribute('href',LATEST_APK)
                assert not requests,requests
                with page.expect_request(LATEST_APK):link.click()
                assert requests==[LATEST_APK],requests
                dialog.get_by_role('button',name='Close',exact=True).last.click()
                page.unroute('**/releases/**',mocked_apk)
            # Verify the design preview link without reaching GitHub or downloading an APK.
            preview=browser.new_page()
            preview.goto(f'http://127.0.0.1:{static.server_port}')
            check_install(preview)
            preview.close()
            def open_account(page):
                page.goto(base)
                page.get_by_role("button",name="Open Saha AI",exact=True).click()
                expect(page.locator("#auth-form")).to_be_visible()
            def create(page,email,name):
                open_account(page)
                page.get_by_role("button",name="Create account",exact=True).click()
                page.get_by_label("Full name").fill(name)
                page.get_by_label("Email address").fill(email)
                page.get_by_label("Password").fill("synthetic passphrase only")
                page.locator("#auth-form button").click()
                expect(page.locator(".workspace")).to_be_visible()
            create(p,"alice@example.invalid","<img src=x onerror=alert(1)>")
            check_install(p)
            expect(p.locator(".profile-info b")).to_have_text("<img src=x onerror=alert(1)>")
            expect(p.locator(".profile img")).to_have_count(0)
            p.get_by_role("button",name="Memories",exact=True).click()
            p.get_by_label("New note").fill("Private note <script>alert(1)</script>")
            p.get_by_role("button",name="Save note").click()
            expect(p.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            expect(p.locator(".memory-row script")).to_have_count(0)
            p.get_by_role("button",name="Shopping list",exact=True).click()
            p.get_by_label("Shopping item").fill("1 kg carrots")
            p.get_by_role("button",name="Add item").click()
            expect(p.get_by_text("1 kg carrots",exact=True)).to_be_visible()
            p.get_by_role("button",name="Reminders",exact=True).click()
            p.get_by_label("Reminder title").fill("Review notes")
            p.get_by_label("Reminder time").fill((datetime.datetime.now()+datetime.timedelta(days=1)).strftime("%Y-%m-%dT%H:%M"))
            p.get_by_role("button",name="Add",exact=True).click()
            expect(p.get_by_text("Review notes",exact=True)).to_be_visible()
            p.get_by_role("button",name="Done",exact=True).click()
            expect(p.get_by_role("button",name="Undo",exact=True)).to_be_visible()
            p.get_by_role("button",name="New chat").click()
            p.get_by_label("Message",exact=True).fill("What is today's weather?")
            p.get_by_role("button",name="Send",exact=True).click()
            if fixture:
                expect(p.get_by_text("Choose Ask local AI",exact=False)).to_be_visible()
                p.get_by_label("Message",exact=True).fill("Explain gravity")
                p.get_by_role("button",name="Ask local AI",exact=True).click()
                expect(p.get_by_text("Synthetic fixture <script>alert(1)</script>",exact=False)).to_be_visible()
                expect(p.locator(".messages script")).to_have_count(0)
                expect(p.get_by_text("Saha · Local AI",exact=True)).to_be_visible()
            else:
                expect(p.get_by_text("No AI provider is connected.",exact=False)).to_be_visible()
                expect(p.get_by_role("button",name="Ask local AI",exact=True)).to_have_count(0)
            p.get_by_role("button",name="Switch to dark theme").click()
            expect(p.locator("html")).to_have_attribute("data-theme","dark")
            p.reload()
            expect(p.locator(".workspace")).to_be_visible()
            expect(p.get_by_text("What is today's weather?",exact=True).first).to_be_visible()
            p.get_by_role("button",name="Memories",exact=True).click()
            expect(p.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            create(q,"bob@example.invalid","Bob")
            q.get_by_role("button",name="Open navigation").click()
            q.get_by_role("button",name="Memories",exact=True).click()
            expect(q.get_by_text("No saved memories.",exact=True)).to_be_visible()
            expect(q.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_have_count(0)
            other=a.new_page()
            other.on("pageerror",lambda exc:errors.append(str(exc)))
            other.goto(base)
            expect(other.locator(".workspace")).to_be_visible()
            other.get_by_role("button",name="Memories",exact=True).click()
            expect(other.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            p.get_by_role("button",name="Sign out",exact=True).click()
            expect(other.locator("#auth-form")).to_be_visible()
            expect(other.locator(".workspace")).to_have_count(0)
            expect(other.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_have_count(0)
            expect(p.locator("#auth-form")).to_be_visible()
            expect(p.locator(".workspace")).to_have_count(0)
            p.get_by_label("Email address").fill("alice@example.invalid")
            p.get_by_label("Password").fill("synthetic passphrase only")
            p.locator("#auth-form button").click()
            expect(p.locator(".workspace")).to_be_visible()
            p.get_by_role("button",name="Memories",exact=True).click()
            expect(p.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            p.get_by_role("button",name="Settings",exact=True).click()
            with p.expect_download() as exported:
                p.get_by_role("button",name="Export JSON",exact=True).click()
            download=exported.value
            assert download.suggested_filename=="saha-workspace.json"
            payload=json.loads(download.path().read_text())
            assert payload["format"]=="saha-web-workspace" and payload["version"]==1
            assert payload["workspace"]["notes"][0]["text"]=="Private note <script>alert(1)</script>"
            assert payload["workspace"]["shopping"][0]["text"]=="1 kg carrots"
            assert payload["workspace"]["reminders"][0]["text"]=="Review notes"
            assert payload["workspace"]["chats"]
            assert set(payload)=={"format","version","exportedAt","workspace"}
            p.get_by_role("button",name="Clear workspace",exact=True).click()
            dialog=p.get_by_role("dialog")
            dialog.get_by_label("Type CLEAR MY WORKSPACE").fill("not confirmed")
            dialog.get_by_label("Current password").fill("synthetic passphrase only")
            dialog.get_by_role("button",name="Permanently clear workspace").click()
            expect(p.get_by_role("status")).to_have_text("Type the exact confirmation phrase.")
            dialog.get_by_label("Type CLEAR MY WORKSPACE").fill("CLEAR MY WORKSPACE")
            dialog.get_by_label("Current password").fill("wrong password")
            dialog.get_by_role("button",name="Permanently clear workspace").click()
            expect(p.get_by_role("status")).to_have_text("Password did not match. Nothing was deleted.")
            dialog.get_by_role("button",name="Close",exact=True).last.click()
            p.get_by_role("button",name="Memories",exact=True).click()
            expect(p.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            other.reload()
            expect(other.locator(".workspace")).to_be_visible()
            other.get_by_role("button",name="Memories",exact=True).click()
            expect(other.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_be_visible()
            p.get_by_role("button",name="Settings",exact=True).click()
            p.get_by_role("button",name="Clear workspace",exact=True).click()
            dialog=p.get_by_role("dialog")
            dialog.get_by_label("Type CLEAR MY WORKSPACE").fill("CLEAR MY WORKSPACE")
            dialog.get_by_label("Current password").fill("synthetic passphrase only")
            dialog.get_by_role("button",name="Permanently clear workspace").click()
            expect(p.locator("#auth-form")).to_be_visible()
            expect(other.locator("#auth-form")).to_be_visible()
            expect(other.get_by_text("Private note <script>alert(1)</script>",exact=True)).to_have_count(0)
            p.get_by_label("Email address").fill("alice@example.invalid")
            p.get_by_label("Password").fill("synthetic passphrase only")
            p.locator("#auth-form button").click()
            expect(p.locator(".workspace")).to_be_visible()
            p.get_by_role("button",name="Memories",exact=True).click()
            expect(p.get_by_text("No saved memories.",exact=True)).to_be_visible()
            p.get_by_label("New note").fill("Synthetic post-clear note")
            p.get_by_role("button",name="Save note").click()
            expect(p.get_by_text("Synthetic post-clear note",exact=True)).to_be_visible()
            other.reload()
            expect(other.locator(".workspace")).to_be_visible()
            other.get_by_role("button",name="Memories",exact=True).click()
            expect(other.get_by_text("Synthetic post-clear note",exact=True)).to_be_visible()
            p.get_by_role("button",name="Settings",exact=True).click()
            p.get_by_role("button",name="Delete account",exact=True).click()
            dialog=p.get_by_role("dialog")
            dialog.get_by_label("Type DELETE MY ACCOUNT").fill("DELETE MY ACCOUNT")
            dialog.get_by_label("Current password").fill("synthetic passphrase only")
            dialog.get_by_role("button",name="Permanently delete account").click()
            expect(p.locator("#auth-form")).to_be_visible()
            expect(other.locator("#auth-form")).to_be_visible()
            expect(other.get_by_text("Synthetic post-clear note",exact=True)).to_have_count(0)
            p.get_by_label("Email address").fill("alice@example.invalid")
            p.get_by_label("Password").fill("synthetic passphrase only")
            p.locator("#auth-form button").click()
            expect(p.get_by_role("status")).to_have_text("Invalid email or password.")
            expect(q.locator(".workspace")).to_be_visible()
            expect(q.get_by_text("No saved memories.",exact=True)).to_be_visible()
            assert errors==[],errors
            browser.close()
        print("Browser smoke PASS: real signup/login/logout, desktop + mobile navigation, dark theme, private persistence, cross-tab sign-out/erase, private export, rejected confirmation and password, account deletion, escaped rendering, explicit latest APK link (mocked, both entry points) and "+("explicit synthetic AI fixture." if fixture else "no AI provider."))
    finally:
        server.terminate();server.wait(timeout=10)
        static.shutdown();static.server_close()
        if fixture:fixture.shutdown();fixture.server_close()
