<div align="center">

<img src="docs/logo.svg" width="112" height="112" alt="Agentic Browser logo">

# Agentic Browser

**An Android browser you can hand over to Claude.**<br>
It reads the page, clicks, types and navigates for you.

**English** · [한국어](#한국어)

[![Release](https://img.shields.io/github/v/release/HPotty36/claude-android-browser?color=0F6B5C)](https://github.com/HPotty36/claude-android-browser/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-0F6B5C)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-0F6B5C?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-0F6B5C?logo=kotlin&logoColor=white)
![Engine: GeckoView](https://img.shields.io/badge/engine-GeckoView-0F6B5C?logo=firefoxbrowser&logoColor=white)

<img src="docs/screenshots/browser.png" width="250" alt="The browser">&nbsp;
<img src="docs/screenshots/chat.png" width="250" alt="The Claude panel">&nbsp;
<img src="docs/screenshots/tabs.png" width="250" alt="The tab list">

[Install](#install) · [Usage](#usage) · [How it works](#how-it-works) · [Safety](#safety) · [Build](#build)

</div>

---

On a desktop you can hand browser work to Claude. On a phone there has been no good way to. This app is an ordinary browser until you tap the ring-shaped **Claude button** in the bottom bar and type something like "Summarize this page" or "Search for running shoes". All it needs is an Anthropic API key; there is no server in between.

> [!NOTE]
> A personal project. It is unofficial and not affiliated with Anthropic. API usage is billed to your own account.

## Features

| | |
| --- | --- |
| **Page control** | Read, click, type, scroll, navigate, screenshot. The page wears a teal border while Claude has the controls. |
| **Confirmation** | Paying, ordering, sending, deleting and changing account settings run only after you tap Continue. |
| **Resizable panel** | Drag the top of the Claude panel to any height. Pull it to the top, or tap the button, for full screen. |
| **Always stoppable** | A stop button stays on screen while Claude works, over a full-screen video too, and one request is capped at 25 actions. When its tap makes the page ask you something ("Delete?"), Claude waits for your answer. |
| **One-handed** | The address, back, forward, bookmark, Claude, tabs and menu all sit in one bar at the bottom. |
| **Tabs** | Keep several pages open; switch or close them from the list. Links that ask for a new window open a new tab. |
| **Search** | DuckDuckGo by default; Google, Naver, Bing and Brave Search in settings. |
| **Ad blocking** | uBlock Origin is built in and on by default; a switch in settings turns it off. |
| **Privacy** | On by default, each with its own switch in Settings → Privacy: new tabs are private (no history, cookies or site data kept once closed; ⋮ → New normal tab opens the other kind), strict tracking protection (trackers, fingerprinting and cryptomining scripts blocked, each site's cookies kept to itself), tracking tags such as utm_source and fbclid taken out of links, HTTPS only (a site without it opens after a warning), and the Global Privacy Control signal. Settings also clears history and cookies. |
| **Bookmarks** | Folders you can open, create, rename and delete; long-press to select many and move or delete them (with undo). Saving a page asks for its folder. Bookmarks you choose to show on the start page appear there with the site's own icon, fetched from the site itself. |
| **Encrypted DNS** | Site lookups go over HTTPS (Cloudflare) by default, which gets past DNS-based blocking. Sites that support ECH also hide their name while connecting. |
| **Desktop site** | Tablets, unfolded foldables and external displays get the desktop version of pages; phones get the mobile one. Settings can force either. |
| **Translation** | In normal tabs, pages that are in neither Korean nor English are translated into Korean by themselves, through the Anthropic API (Claude Sonnet). In a private tab, which is what new tabs are by default, nothing is sent until you tap ⋮ → Translate page. What is on screen comes first, within seconds; the rest of the page is translated as you scroll towards it, and text the page adds or redraws later (a header that appears late, comments that load) is translated as it appears. ⋮ → Translate page does it for any page. While it works, tapping the ring in the address bar shows how far it has got and lets you cancel; once done, tapping the icon brings the original back. A red icon means some of the text could not be translated; tap it to try that part again. Settings can turn the automatic part off or translate into English instead. |
| **Keyboard and wide windows** | With a keyboard attached: Ctrl+L address, Ctrl+T / Ctrl+W new and close tab, Ctrl+Tab switch tab, Ctrl+R or F5 reload, Alt+← / Alt+→ back and forward, Ctrl+D bookmark, Ctrl+F or F3 find on the page, Ctrl+J Claude (the cursor lands in its message box), Esc cancels. In the message box Enter sends and Shift+Enter starts a new line. Right-click a link to open it in a new tab or copy it. On a window wider than it is tall (a monitor, a tablet, a phone on its side) Claude sits beside the page. The bottom bar floats over the page instead of taking a strip of its own, on a phone as on a wide window, and the page runs down behind the navigation bar; the page still scrolls clear of the bar. |
| **Links from other apps** | Links opened or shared from other apps arrive in a normal tab (not a private one, so sites you are signed in to know you), including from apps that open links in a "custom tab" (X, Discord, Gmail). Back from such a tab returns to the app it came from. Settings has a row that makes this the default browser. |
| **Sign-in windows** | A window a page opens to sign in closes by itself when the sign-in is done and the page that opened it comes back. Until then, back or the arrow in the address bar returns to that page. |
| **Downloads** | Files a page offers are saved to Download/AgenticBrowser, with progress in a notification. ⋮ → Downloads lists them; tap one to open it. |
| **Camera, microphone and location** | A page that asks for them (a video call, an online exam's camera check, a map) gets a question first; with several cameras you choose the front or the back one. Android's own permission is asked for at the same moment. A page that asks for the camera and the microphone together gets both or neither. What you allow holds for that site in that tab until the tab is closed, and nothing is written down after that. Block keeps the site from asking again until you reload; tapping outside the question only puts it aside. |
| **Page dialogs** | Alerts, confirmations and prompts, lists (`<select>`), date and time pickers, colour pickers, file uploads (from your files or straight from the camera), a site's own sign-in box, "leave this page?" and "send the form again?", windows a page tries to open by itself, and a page's share button all reach you. An alert from an advert or another site inside the page says where it is from. A page that keeps showing dialogs or opening windows can be stopped until you reload. Files and photos given to a page are deleted from the app when its tab closes. A tab in the background keeps its question until you open it. |
| **History** | Pages opened in normal tabs are kept under ⋮ → History, by day, searchable, each one removable. Typing an address suggests matching bookmarks and pages from the history. Private tabs leave nothing, and clearing history and cookies in settings clears it too. |
| **Find and share** | ⋮ → Find in page (or Ctrl+F / F3) highlights every match and steps through them, showing which one of how many. ⋮ → Share page sends the address to another app. |
| **Full screen** | A video or game that asks for the whole screen gets it, without the bars; back returns. |
| **Videos on X** | On a post's page on x.com, a download button in the address bar saves the post's video in the quality you pick. It works with your own sign-in, so it reaches what your account can see. Claude can do it too ("save this video"). Saved videos are for your own keeping; reposting someone else's video needs their permission. |
| **Hands off to apps** | A link meant for an app, such as a sign-in returning to its app or a payment app, asks before it opens there. |
| **Google sign-in** | Built on the Firefox engine (GeckoView), so the Google sign-in that WebView apps are refused works. |
| **Import from Chrome** | Bookmarks (HTML) and passwords (CSV), with saved logins filled in on sign-in pages. |
| **Kept on the device** | The API key and passwords are encrypted with an Android Keystore key and never leave the phone. |
| **Updates itself** | Checks GitHub for a new release once a day and from settings, then downloads and installs it in the app. |
| **English and Korean** | Follows the system language, or pick one in settings. Claude answers in the same language. |

## Install

1. Download `agentic-browser-*.apk` from the [latest release](https://github.com/HPotty36/claude-android-browser/releases/latest).
2. Open the file on your phone. The first time, Android asks you to allow installs from that source.

Runs on arm64 devices with Android 8.0 or later. The APK is about 100 MB because it carries the browser engine.

Later versions install from inside the app: **Settings → Update**. Android asks once to let the app install updates, and accepts only an APK signed with the same key as the one installed.

## Usage

1. Save your key under **Settings → Anthropic API key**. Keys are created in the [Claude Console](https://console.anthropic.com/).
2. Tap the ring-shaped **Claude button** in the bottom bar and type a task.
3. When an action needs confirming, choose Continue or Cancel on the bar that appears.

Bring your Chrome data over under **Settings → Import from Chrome**.

- **Bookmarks:** the HTML file from ⋮ > Export bookmarks in the bookmark manager of Chrome on a computer
- **Passwords:** the CSV file from Chrome Settings > Google Password Manager > Settings > Export passwords. Delete the CSV once it is imported.

Nothing syncs. Changes made in Chrome later need importing again.

## How it works

```mermaid
sequenceDiagram
    participant U as You
    participant A as App (AgentLoop)
    participant C as Claude API
    participant P as Page (built-in extension)
    U->>A: "Search for running shoes"
    loop until done or stopped (25 actions at most)
        A->>C: conversation + tools
        C-->>A: tool call (read_page, click, type …)
        opt paying, sending, deleting …
            A->>U: Go ahead?
            U-->>A: Continue / Cancel
        end
        A->>P: run it
        P-->>A: result
    end
    A-->>U: answer
```

Claude is sent a numbered text list of the buttons, links and inputs rather than screenshots. It costs fewer tokens and clicks land where they should.

```
[1] link "Log in"
[2] textbox "Search" value=""
[3] button "Search"
--- page text ---
…
```

| Where | What |
| --- | --- |
| `browser/` | Tabs, GeckoView sessions and the browser screen |
| `assets/agent/` | The built-in extension that reads and operates the page |
| `page/` | `PageDriver`, which talks to the extension |
| `agent/` | API client, tool definitions, the action loop, the confirmation check |
| `chat/` | The Claude panel |
| `bookmarks/`, `passwords/` | Chrome file parsers, storage, autofill |
| `settings/` | Encrypted API key, model, search engine, language, import |
| `update/` | Release check, APK download, hand-off to the system installer |
| `ui/` | Theme and every string in both languages |

## Safety

- **Translation sends page text to Anthropic.** With automatic translation on (the default), the text on and near the screen of a page in a foreign language in a normal tab goes to the Anthropic API as soon as the page opens, and more as you scroll, billed to your key. A private tab, or a page with a password field, is never translated by itself. Turn it off in Settings → Translation if you do not want that.
- **Passwords never reach Claude.** The value of a password field is always blanked in what Claude reads, and such a page is never captured. Claude cannot type into a password field and has no tool that reads saved passwords.
- **Confirmation has two layers.** An action is confirmed when Claude marks it risky, and also when the button's label says pay, order, send, delete, confirm, share or the like. Claude opening an address on another site, or on your own network, is confirmed too.
- **Text on the page is not treated as instructions.** No defence against prompt injection is complete, so on accounts that matter, read the confirmation before you continue.
- **Page content is sent to the Anthropic API only while Claude is working** on your request.
- **The install permission is used only for the app's own updates**, downloaded from this repository's releases and checked against the size and SHA-256 GitHub lists.

## Known limits

- Translation follows a page for up to about 60,000 characters of new text after the first screen; past that (a very long endless feed), new text stays as it was until you translate again.
- Open tabs are gone when the app is closed, and so is a download that was still on its way.
- Saving a video on X works by reading what X sends its own page. X changes its site often, and the button simply does not appear when the app cannot find the video.
- Claude works in the tab you are looking at. Switch to another tab of the same kind mid-task and it carries on there. Normal and private tabs have separate chats, so moving from one kind to the other stops it.
- Keep the browser on screen while Claude works. A page opened in a new tab while the app is in the background may not finish loading until you come back to it.
- Sign-ins that return to their app through an ordinary `https://` link (an app link) stay in the browser. Dragging the side panel wider is not there yet.
- Claude cannot read or operate elements inside iframes.
- Encrypted DNS does not get past blocking that reads the site name from the connection (SNI) unless the site supports ECH. The ad blocker and tracking protection have no per-site switch yet.
- With private tabs on (the default), sites you sign in to forget you when the app closes, and nothing goes into the history. Turn private tabs off in Settings → Privacy, or use ⋮ → New normal tab, for sites you want to stay signed in to.
- Android's backup and phone-to-phone transfer leave this app out, so that passwords and history do not leave the phone. On a new phone, import bookmarks and passwords again and enter the API key.
- Tor is not built in. Orbot or Tor VPN can send just this app through Tor with their per-app setting; Claude and translation requests then go through Tor too.
- Password autofill and the import screens are covered by automated tests down to storage; they have not had much use on real sites.

## Build

Android Studio (with its bundled JBR) is required. Missing SDK platforms download on the first build.

```bash
./gradlew :app:installDebug              # install on a connected phone
./gradlew :app:testDebugUnitTest         # unit tests
./gradlew :app:connectedDebugAndroidTest # tests that run on the phone
./gradlew :app:assembleRelease           # release APK
```

Debug builds install as a separate app, `dev.agentbrowser.debug`, and leave the data of a release install alone. Release signing reads `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); without it the debug key is used.

<details>
<summary><code>Unable to establish loopback connection</code> on Windows</summary>

The temp folder path is the problem. Point `TEMP` and `TMP` at a path without spaces or non-ASCII characters, set the following, and run again.

```
JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=<path> -Djava.io.tmpdir=<path>
```

</details>

## License

[MIT](LICENSE). The browser engine, [GeckoView](https://mozilla.github.io/geckoview/), is under the Mozilla Public License 2.0, and the bundled ad blocker, [uBlock Origin](https://github.com/gorhill/uBlock), is under the GPLv3. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

<div align="center">

# 한국어

**Claude가 페이지를 읽고 대신 조작해 주는 안드로이드 브라우저**

[English](#agentic-browser) · **한국어**

[설치](#설치) · [쓰는 법](#쓰는-법) · [동작 방식](#동작-방식) · [안전장치](#안전장치) · [직접 빌드](#직접-빌드)

</div>

앱 이름은 **에이전틱 브라우저**입니다. 데스크톱에서는 브라우저 작업을 Claude에게 맡길 수 있지만 폰에서는 방법이 마땅치 않습니다. 이 앱은 평소에는 평범한 브라우저이고, 필요할 때 하단 바의 고리 모양 **Claude 버튼**을 눌러 "이 페이지 요약해 줘", "운동화 검색해 줘"처럼 시키면 됩니다. Anthropic API 키만 있으면 되고 별도 서버는 없습니다.

> [!NOTE]
> 개인 프로젝트이며 Anthropic과 관련이 없는 비공식 앱입니다. API 사용 요금은 본인 계정에 청구됩니다.

## 기능

| | |
| --- | --- |
| **페이지 조작** | 읽기, 클릭, 입력, 스크롤, 이동, 화면 캡처. Claude가 조작하는 동안 페이지에 청록색 테두리가 둘러집니다. |
| **확인 절차** | 결제, 주문, 전송, 삭제, 계정 설정 변경은 "진행"을 눌러야 실행됩니다. |
| **패널 크기 조절** | Claude 패널의 위쪽을 끌어 원하는 높이로 조절합니다. 끝까지 올리거나 버튼을 누르면 전체 화면이 됩니다. |
| **언제든 중지** | 작업 중에는 전체 화면 영상을 볼 때도 중지 버튼이 항상 화면에 있고, 한 번의 지시에서 동작은 최대 25회입니다. Claude가 누른 버튼 때문에 페이지가 "삭제할까요?"처럼 물으면 답할 때까지 기다립니다. |
| **한 손 조작** | 주소창과 뒤로, 앞으로, 북마크, Claude 버튼, 탭, 메뉴가 화면 아래의 바 하나에 모여 있습니다. |
| **탭** | 여러 페이지를 열어 두고 목록에서 바꾸거나 닫습니다. 새 창으로 열리는 링크는 새 탭이 됩니다. |
| **검색** | 기본 검색 엔진은 DuckDuckGo이고, 설정에서 Google, 네이버, Bing, Brave Search로 바꿀 수 있습니다. |
| **광고 차단** | uBlock Origin이 내장돼 기본으로 켜져 있고, 설정에서 끌 수 있습니다. |
| **개인정보 보호** | 모두 기본으로 켜져 있고 설정 → 개인정보 보호에서 하나씩 끌 수 있습니다. 새 탭은 사생활 보호 탭(닫으면 방문 기록·쿠키·사이트 데이터를 남기지 않음, ⋮ → 새 일반 탭으로 다른 종류도 열 수 있음), 엄격한 추적 방지(추적기·지문 수집·암호화폐 채굴 스크립트 차단, 사이트마다 쿠키를 따로 보관), 링크의 utm_source·fbclid 같은 추적 꼬리표 제거, HTTPS 전용(지원하지 않는 사이트는 경고 후 열기), Global Privacy Control 신호. 설정에서 방문 기록과 쿠키도 지울 수 있습니다. |
| **북마크** | 폴더를 열고, 만들고, 이름을 바꾸고, 지울 수 있습니다. 길게 눌러 여러 개를 골라 옮기거나 지우고(되돌리기 가능), 페이지를 저장할 때 폴더를 고릅니다. 시작 화면에 표시하도록 고른 북마크만 그 사이트에서 직접 받은 아이콘으로 시작 화면에 나옵니다. |
| **암호화 DNS** | 주소 조회를 기본으로 HTTPS(Cloudflare)로 보내 DNS 차단을 지나갑니다. ECH를 지원하는 사이트는 접속할 때 이름도 가려집니다. |
| **데스크톱 사이트** | 태블릿, 펼친 폴더블, 외부 디스플레이에서는 데스크톱 버전으로, 폰에서는 모바일 버전으로 엽니다. 설정에서 한쪽으로 고정할 수 있습니다. |
| **번역** | 일반 탭에서는 한국어도 영어도 아닌 페이지를 Anthropic API(Claude Sonnet)로 알아서 한국어로 번역합니다. 비공개 탭(새 탭의 기본값)에서는 ⋮ → 페이지 번역을 눌러야 글을 보내고 번역합니다. 화면에 보이는 부분이 몇 초 안에 먼저 바뀌고, 나머지는 스크롤해서 다가가는 대로 번역합니다. 페이지가 나중에 덧붙이거나 다시 그리는 글(늦게 뜨는 상단 메뉴, 불러오는 댓글)도 나타나는 대로 번역합니다. ⋮ → 페이지 번역으로 어느 페이지든 번역할 수 있습니다. 번역 중에는 주소창의 링을 누르면 진행 정도를 보고 취소할 수 있고, 다 끝난 뒤 아이콘을 누르면 원문으로 돌아갑니다. 아이콘이 빨간색이면 일부를 번역하지 못한 것이고, 누르면 그 부분만 다시 시도합니다. 설정에서 자동 번역을 끄거나 영어로 번역하게 바꿀 수 있습니다. |
| **키보드와 넓은 창** | 키보드를 연결하면 Ctrl+L 주소창, Ctrl+T / Ctrl+W 새 탭과 탭 닫기, Ctrl+Tab 탭 전환, Ctrl+R 또는 F5 새로고침, Alt+← / Alt+→ 뒤로와 앞으로, Ctrl+D 북마크, Ctrl+F 또는 F3 페이지에서 찾기, Ctrl+J Claude(커서가 입력창으로 갑니다), Esc 취소를 씁니다. Claude 입력창에서는 Enter로 보내고 Shift+Enter로 줄을 바꿉니다. 링크를 오른쪽 클릭하면 새 탭에서 열거나 주소를 복사합니다. 가로가 세로보다 긴 창(모니터, 태블릿, 가로로 돌린 폰)에서는 Claude 패널이 페이지 옆에 놓입니다. 하단 바는 폰에서도 넓은 창에서처럼 따로 띠를 차지하지 않고 페이지 위에 떠 있고, 페이지는 화면 아래 끝(내비게이션 바 뒤)까지 채웁니다. 끝까지 내리면 페이지가 바에 가리지 않게 올라옵니다. |
| **다른 앱의 링크** | 다른 앱에서 열거나 공유한 링크가 일반 탭으로 열립니다(사생활 보호 탭이 아니라서 로그인한 사이트는 로그인된 채로 열립니다). 링크를 "커스텀 탭"으로 여는 앱(X, 디스코드, Gmail)에서도 됩니다. 그렇게 열린 탭에서 뒤로 가면 원래 앱으로 돌아갑니다. 설정에서 기본 브라우저로 지정할 수 있습니다. |
| **로그인 창** | 페이지가 로그인하려고 연 창은 로그인이 끝나면 닫히고, 창을 연 페이지로 돌아옵니다. 그 전에도 뒤로 가기나 주소창의 화살표로 돌아갈 수 있습니다. |
| **다운로드** | 페이지가 내려 주는 파일을 Download/AgenticBrowser에 저장하고, 진행 정도를 알림으로 보여 줍니다. ⋮ → 다운로드에서 받은 파일을 보고 눌러서 엽니다. |
| **카메라·마이크·위치** | 페이지가 요청하면(화상 통화, 온라인 시험의 카메라 점검, 지도) 먼저 허용할지 묻습니다. 카메라가 여러 개면 전면과 후면 중에 고릅니다. 안드로이드 권한도 그때 함께 묻습니다. 카메라와 마이크를 함께 요청한 페이지에는 둘 다 허용하거나 둘 다 거절합니다. 허용한 사이트는 그 탭을 닫을 때까지 다시 묻지 않고, 탭을 닫으면 허용한 내용이 남지 않습니다. 차단하면 새로고침할 때까지 다시 묻지 않고, 창 바깥을 누르면 이번만 거절합니다. |
| **페이지 대화 상자** | 알림·확인·입력 창, 목록(`<select>`), 날짜·시간 선택, 색 선택, 파일 업로드(파일에서 고르거나 카메라로 바로 찍기), 사이트 자체 로그인 창, "이 페이지에서 나갈까요?"와 "양식을 다시 보낼까요?", 페이지가 스스로 열려는 창, 페이지의 공유 버튼이 모두 동작합니다. 페이지 안의 광고나 다른 사이트가 띄운 알림은 어디서 온 것인지 표시합니다. 대화 상자나 새 창을 계속 띄우는 페이지는 새로고침할 때까지 막을 수 있습니다. 페이지에 올린 파일과 사진은 탭을 닫으면 앱에서 지워집니다. 백그라운드 탭의 질문은 그 탭을 열 때 나타납니다. |
| **방문 기록** | 일반 탭에서 연 페이지를 ⋮ → 방문 기록에 날짜별로 모아 둡니다. 검색하고 하나씩 지울 수 있습니다. 주소창에 입력하면 맞는 북마크와 방문 기록을 제안합니다. 사생활 보호 탭은 기록을 남기지 않고, 설정의 방문 기록과 쿠키 지우기로 함께 지워집니다. |
| **찾기와 공유** | ⋮ → 페이지에서 찾기(Ctrl+F / F3)로 일치하는 곳을 모두 표시하고, 몇 번째인지 보면서 하나씩 넘겨 봅니다. ⋮ → 페이지 공유로 주소를 다른 앱에 보냅니다. |
| **전체 화면** | 영상이나 게임이 전체 화면을 요청하면 바를 모두 숨기고 화면 전체를 씁니다. 뒤로 가기로 돌아옵니다. |
| **X 영상 저장** | x.com의 게시물 페이지에서 주소창의 다운로드 버튼을 누르면 화질을 골라 영상을 저장합니다. 내 로그인으로 보는 페이지를 그대로 쓰므로 내 계정이 볼 수 있는 영상까지 됩니다. Claude에게 "이 영상 받아 줘"라고 시켜도 됩니다. 저장한 영상은 개인 보관용이고, 남의 영상을 다시 올리려면 올린 사람의 허락이 필요합니다. |
| **앱으로 넘기기** | 로그인 후 앱으로 돌아가는 링크나 결제 앱 링크처럼 다른 앱을 여는 링크는 확인을 받고 그 앱에서 엽니다. |
| **구글 로그인** | 파이어폭스 엔진(GeckoView)을 써서 WebView 앱에서 막히는 구글 로그인이 됩니다. |
| **Chrome에서 가져오기** | 북마크(HTML)와 비밀번호(CSV)를 가져오고, 로그인 화면에서 자동으로 채웁니다. |
| **기기 안에 보관** | API 키와 비밀번호는 Android Keystore 키로 암호화해 기기에만 저장합니다. |
| **앱 안에서 업데이트** | 하루에 한 번, 그리고 설정에서 누를 때 GitHub의 새 릴리스를 확인하고 앱 안에서 내려받아 설치합니다. |
| **한국어와 영어** | 시스템 언어를 따르거나 설정에서 고릅니다. Claude도 같은 언어로 답합니다. |

## 설치

1. [최신 릴리스](https://github.com/HPotty36/claude-android-browser/releases/latest)에서 `agentic-browser-*.apk`를 내려받습니다.
2. 폰에서 파일을 열어 설치합니다. 처음이면 "출처를 알 수 없는 앱 설치"를 허용해야 합니다.

Android 8.0 이상의 arm64 기기에서 동작합니다. 브라우저 엔진이 들어 있어 APK가 100MB 정도입니다.

이후 버전은 앱 안의 **설정 → 업데이트**에서 설치합니다. 처음 한 번 이 앱의 업데이트 설치를 허용해야 하고, 설치된 앱과 같은 키로 서명된 APK만 설치됩니다.

## 쓰는 법

1. **설정 → Anthropic API 키**에 키를 저장합니다. 키는 [Claude Console](https://console.anthropic.com/)에서 만듭니다.
2. 하단 바의 고리 모양 **Claude 버튼**을 누르고 할 일을 적습니다.
3. 확인이 필요한 동작이 나오면 화면에 뜨는 "진행" 또는 "취소"를 고릅니다.

Chrome 데이터는 **설정 → Chrome에서 가져오기**에서 옮깁니다.

- **북마크:** PC Chrome의 북마크 관리자에서 ⋮ > 북마크 내보내기로 만든 HTML 파일
- **비밀번호:** Chrome 설정 > Google 비밀번호 관리자 > 설정 > 비밀번호 내보내기로 만든 CSV 파일. 가져온 뒤 CSV 파일은 삭제하세요.

자동 동기화는 없습니다. Chrome에서 바뀐 내용은 다시 가져와야 합니다.

## 동작 방식

흐름 다이어그램과 코드 구조는 [영어 설명](#how-it-works)과 같습니다. Claude에게는 스크린샷 대신 버튼, 링크, 입력창에 번호를 붙인 텍스트 목록을 보냅니다. 토큰이 적게 들고 클릭이 정확합니다.

## 안전장치

- **번역은 페이지의 글을 Anthropic으로 보냅니다.** 자동 번역이 켜져 있으면(기본값) 일반 탭에서 외국어 페이지를 열 때 화면과 그 근처의 글이 바로 Anthropic API로 가고, 스크롤하면 더 가며, 요금은 내 키에 청구됩니다. 비공개 탭과 비밀번호 입력창이 있는 페이지는 알아서 번역하지 않습니다. 원하지 않으면 설정 → 번역에서 끄세요.
- **비밀번호는 Claude에게 가지 않습니다.** 비밀번호 입력창의 값은 페이지 내용에서 항상 비우고, 그런 화면은 캡처하지 않습니다. Claude는 비밀번호 입력창에 입력할 수 없고 저장된 비밀번호를 읽는 도구도 없습니다.
- **확인 절차는 두 겹입니다.** Claude가 위험하다고 표시한 동작과, 버튼 글자에 결제·주문·전송·삭제·확인·공유 같은 단어가 있는 동작 모두 확인을 받습니다. Claude가 다른 사이트나 내부 네트워크 주소를 열 때도 확인을 받습니다.
- **페이지 안의 문장은 지시로 다루지 않습니다.** 다만 프롬프트 인젝션을 완전히 막는 방법은 없으므로, 중요한 계정에서는 확인 창의 내용을 읽고 진행하세요.
- **페이지 내용은 Claude에게 시킨 동안에만** Anthropic API로 전송됩니다.
- **설치 권한은 이 앱의 업데이트에만 씁니다.** 이 저장소의 릴리스에서 내려받고, GitHub에 적힌 크기와 SHA-256과 맞는지 확인한 뒤 설치합니다.

## 알려진 한계

- 번역은 첫 화면 뒤로 새로 나타나는 글을 약 6만 자까지 따라갑니다. 그보다 길어지면(아주 긴 무한 스크롤 피드) 그 뒤의 글은 다시 번역하기 전까지 그대로입니다.
- 열어 둔 탭은 앱을 종료하면 사라지고, 받던 중인 파일도 끊깁니다.
- X 영상 저장은 X가 자기 페이지에 보내는 내용을 읽어서 동작합니다. X는 사이트를 자주 바꾸며, 앱이 영상을 찾지 못하면 버튼이 나타나지 않습니다.
- Claude는 지금 보고 있는 탭에서만 동작합니다. 작업 중에 같은 종류의 탭으로 바꾸면 바꾼 탭에서 이어 갑니다. 일반 탭과 비공개 탭은 대화가 따로라서, 다른 종류의 탭으로 옮기면 작업을 멈춥니다.
- Claude가 일하는 동안에는 브라우저를 화면에 띄워 두세요. 앱이 백그라운드에 있을 때 새 탭에서 연 페이지는 다시 돌아올 때까지 다 열리지 않을 수 있습니다.
- 일반 `https://` 주소(앱 링크)로 앱에 돌아가는 로그인은 브라우저에 머뭅니다. 옆 패널 너비 조절은 아직 없습니다.
- iframe 안의 요소는 Claude가 읽거나 조작하지 못합니다.
- 암호화 DNS는 접속 과정에서 사이트 이름(SNI)을 읽는 차단은 지나가지 못합니다. 사이트가 ECH를 지원할 때만 예외입니다. 광고 차단과 추적 방지를 사이트별로 끄는 기능은 아직 없습니다.
- 사생활 보호 탭이 켜져 있으면(기본값) 로그인한 사이트도 앱을 닫으면 로그아웃되고, 방문 기록에도 남지 않습니다. 로그인을 유지하고 싶은 사이트는 설정 → 개인정보 보호에서 사생활 보호 탭을 끄거나 ⋮ → 새 일반 탭에서 여세요.
- 안드로이드 백업과 기기 간 옮기기에 이 앱의 데이터는 들어가지 않습니다. 비밀번호와 방문 기록이 폰 밖으로 나가지 않게 하려는 것입니다. 새 폰에서는 북마크와 비밀번호를 다시 가져오고 API 키를 다시 입력하세요.
- Tor는 내장되어 있지 않습니다. Orbot이나 Tor VPN의 앱별 설정으로 이 앱만 Tor로 보낼 수 있고, 그러면 Claude와 번역 요청도 Tor를 거칩니다.
- 비밀번호 자동 입력과 가져오기 화면은 자동 테스트로 저장소까지만 검증했고, 실제 사이트에서의 동작은 충분히 써 보지 못했습니다.

## 직접 빌드

명령과 서명 설정은 [영어 설명](#build)과 같습니다. 디버그 빌드는 `dev.agentbrowser.debug`라는 별도 앱으로 설치되어 릴리스로 설치한 앱의 데이터를 건드리지 않습니다.

## 라이선스

[MIT](LICENSE). 브라우저 엔진 [GeckoView](https://mozilla.github.io/geckoview/)는 Mozilla Public License 2.0을, 함께 들어 있는 광고 차단기 [uBlock Origin](https://github.com/gorhill/uBlock)은 GPLv3를 따릅니다. [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)를 참고하세요.
