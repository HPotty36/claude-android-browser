package dev.agentbrowser.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** What the user picked in settings. */
enum class Language(val id: String) { SYSTEM("system"), ENGLISH("en"), KOREAN("ko") }

fun languageById(id: String?): Language = Language.entries.firstOrNull { it.id == id } ?: Language.SYSTEM

/** The strings for the chosen language; "system" means Korean on a Korean device and English anywhere else. */
fun stringsFor(language: Language, deviceLanguage: String): Strings = when (language) {
    Language.ENGLISH -> En
    Language.KOREAN -> Ko
    Language.SYSTEM -> if (deviceLanguage == "ko") Ko else En
}

val LocalStrings = staticCompositionLocalOf<Strings> { En }

/** Every piece of text the app shows. What goes to Claude (tool descriptions, tool results) is not here. */
interface Strings {
    /** The language Claude is told to answer in. */
    val replyLanguage: String

    // Browser
    val searchHint: String
    val back: String
    val forward: String
    val reload: String
    val stopLoading: String
    val clear: String
    val editAddress: String
    val addBookmark: String
    val removeBookmark: String
    val menu: String
    val claudePanel: String
    val openChat: String
    val newTab: String
    val bookmarks: String
    val home: String
    val settings: String
    val closeTab: String
    val claudeWorking: String
    val stop: String
    val suggestSummary: String
    val suggestPrice: String
    fun tabCount(count: Int): String

    // Chat
    val newChat: String
    val expandPanel: String
    val shrinkPanel: String
    val closePanel: String
    val resizePanel: String
    val send: String
    val taskHint: String
    val working: String
    val confirmTitle: String
    val cancel: String
    val proceed: String
    val openSettings: String
    val checkApiKey: String
    val connectionLost: String
    val stepLimitReached: String
    val stopped: String
    val stoppedForTab: String

    // What Claude is doing, as shown in the chat
    val actionReadPage: String
    val actionScrollUp: String
    val actionScrollDown: String
    val actionScreenshot: String
    fun actionClick(label: String): String
    fun actionType(label: String, text: String, submit: Boolean): String
    fun actionNavigate(target: String): String
    fun unnamedElement(ref: Int): String

    // Settings
    val apiKeyTitle: String
    val apiKeyNote: String
    val save: String
    val delete: String
    val showKey: String
    val hideKey: String
    val model: String
    val customModel: String
    val modelId: String
    val searchEngine: String
    val naver: String
    val language: String
    val languageSystem: String
    val languageEnglish: String
    val languageKorean: String
    fun apiKeySaved(lastFour: String): String

    // Links meant for other apps
    val openInApp: String
    val open: String
    val noAppForLink: String

    // Desktop site
    val desktopSite: String
    val desktopSiteAuto: String
    val desktopSiteAlways: String
    val desktopSiteNever: String

    // Protection
    val translation: String
    val autoTranslate: String
    val autoTranslateNote: String
    val translateTo: String
    val translatePage: String
    val showOriginal: String
    val cancelTranslation: String
    /** Where a translation stands: [done] of [total] requests back, both 0 while the page is being read. */
    fun translating(done: Int, total: Int): String
    val translatedTapForOriginal: String
    val translationFailed: String
    val partlyTranslated: String
    val translateTheRest: String
    val translateNeedsKey: String
    val openInNewTab: String
    val copyLink: String
    val protection: String
    val adBlock: String
    val adBlockNote: String
    val encryptedDns: String
    val encryptedDnsNote: String
    val strictTracking: String
    val strictTrackingNote: String
    val stripTracking: String
    val stripTrackingNote: String
    val httpsOnly: String
    val httpsOnlyNote: String
    val doNotTrack: String
    val doNotTrackNote: String
    val privateTabs: String
    val privateTabsNote: String
    val newPrivateTab: String
    val newNormalTab: String
    val privateTab: String
    val clearBrowsingData: String
    val clearBrowsingDataNote: String
    val clearBrowsingDataQuestion: String
    val clearBrowsingDataWarning: String
    val browsingDataCleared: String
    val httpsOnlyTitle: String
    /** %s is the site's name. */
    val httpsOnlyBody: String
    val httpsOnlyBack: String
    val httpsOnlyContinue: String

    // Update
    val update: String
    val checkForUpdates: String
    val checkingForUpdates: String
    val upToDate: String
    val installingUpdate: String
    val updateFailed: String
    val retry: String
    val updateMenu: String
    val updateDebugNote: String
    fun currentVersion(version: String): String
    fun updateAvailable(version: String): String
    fun downloadUpdate(megabytes: Int): String
    fun downloadingUpdate(percent: Int): String

    // Import from Chrome
    val importTitle: String
    val importBookmarks: String
    val importBookmarksNote: String
    val importBookmarksHelp: String
    val importPasswords: String
    val importPasswordsNote: String
    val importPasswordsHelp: String
    val savedPasswords: String
    val howToExport: String
    val noBookmarksInFile: String
    val notAPasswordCsv: String
    val deleteCsvTitle: String
    val deleteCsvBody: String
    val ok: String
    fun importedBookmarks(added: Int, skipped: Int): String
    fun importedPasswords(added: Int, skipped: Int): String

    // Bookmarks and passwords
    val noBookmarks: String
    val newFolder: String
    val folderName: String
    val renameFolder: String
    val deleteFolder: String
    fun deleteFolderQuestion(name: String): String
    fun folderHolds(count: Int): String
    val deleteBookmarksToo: String
    val keepBookmarks: String
    val folderNameTaken: String
    val folderDeleted: String
    val select: String
    val selectAll: String
    fun selectedCount(count: Int): String
    val moveToFolder: String
    val move: String
    fun bookmarksDeleted(count: Int): String
    val bookmarksMoved: String
    val emptyFolder: String
    val showOnStartPage: String
    val removeFromStartPage: String
    val editBookmark: String
    val bookmarkTitle: String
    val folder: String
    fun bookmarkCount(count: Int): String
    val moreActions: String
    val bookmarkDeleted: String
    val undo: String
    val confirmIdentity: String
    val noSavedPasswords: String
    val noUsername: String
    val showPassword: String
    val copyPassword: String
    val copied: String
    val deletePasswordTitle: String
    val savePasswordTitle: String
    val notNow: String
    val chooseAccount: String

    // Links from other apps and windows pages open
    val backToOpener: String
    val makeDefaultBrowser: String
    val isDefaultBrowser: String
    val defaultBrowserNote: String

    // Downloads and saving videos
    val downloads: String
    val noDownloads: String
    val downloadSaved: String
    val downloadFailed: String
    val noAppForFile: String
    val saveVideo: String
    val actionSaveVideo: String
    fun downloadStarted(name: String): String
    fun downloadFinished(name: String): String
    fun downloadDidNotFinish(name: String): String
    fun videoNumber(number: Int): String

    // A page asking for the camera, the microphone, the user's location
    fun asksForCamera(site: String): String
    fun asksForMicrophone(site: String): String
    fun asksForCameraAndMicrophone(site: String): String
    fun asksForLocation(site: String): String
    fun asksForStorage(site: String): String
    fun asksForLocalNetwork(site: String): String
    fun shownInside(site: String): String
    val frontCamera: String
    val backCamera: String
    fun cameraNumber(number: Int): String
    fun requestedByPart(site: String): String
    val blockLasts: String
    val permissionAllow: String
    val permissionBlock: String
    val permissionOffInAndroid: String

    // Questions a page puts to the user
    fun pageSays(site: String): String
    val stopDialogs: String
    fun signInTo(site: String): String
    val username: String
    val password: String
    val signIn: String
    val signInFailed: String
    val leavePageTitle: String
    val leavePageText: String
    val leave: String
    val stay: String
    val resendTitle: String
    val resendText: String
    val resend: String
    fun popupBlocked(site: String): String
    val uploadFile: String
    val chooseFiles: String
    val takePhoto: String
    val recordVideo: String
    val chooseColor: String
    val hexColor: String
    val setTime: String

    // History, finding on a page, sharing, full screen
    val history: String
    val noHistory: String
    val searchHistory: String
    fun noMatchesFor(query: String): String
    val clearHistory: String
    val clearHistoryQuestion: String
    val today: String
    val yesterday: String
    fun dayHeading(date: java.time.LocalDate): String
    val deleteFromHistory: String
    val findInPage: String
    fun findCount(current: Int, total: Int): String
    val previousMatch: String
    val nextMatch: String
    val closeFind: String
    val sharePage: String
    val fullScreenHint: String
}

object En : Strings {
    override val replyLanguage = "English"

    override val searchHint = "Search or enter address"
    override val back = "Back"
    override val forward = "Forward"
    override val reload = "Reload"
    override val stopLoading = "Stop loading"
    override val clear = "Clear"
    override val editAddress = "Edit address"
    override val addBookmark = "Add bookmark"
    override val removeBookmark = "Remove bookmark"
    override val menu = "Menu"
    override val claudePanel = "Claude panel"
    override val openChat = "Open chat"
    override val newTab = "New tab"
    override val bookmarks = "Bookmarks"
    override val home = "Home"
    override val settings = "Settings"
    override val closeTab = "Close tab"
    override val claudeWorking = "Claude is working"
    override val stop = "Stop"
    override val suggestSummary = "Summarize this page"
    override val suggestPrice = "Find the price here"
    override fun tabCount(count: Int) = if (count == 1) "1 tab" else "$count tabs"

    override val newChat = "New chat"
    override val expandPanel = "Expand to full screen"
    override val shrinkPanel = "Shrink panel"
    override val closePanel = "Close panel"
    override val resizePanel = "Drag to resize the panel"
    override val send = "Send"
    override val taskHint = "Give Claude a task"
    override val working = "Working"
    override val confirmTitle = "Go ahead?"
    override val cancel = "Cancel"
    override val proceed = "Continue"
    override val openSettings = "Open settings"
    override val checkApiKey = "Check your API key."
    override val connectionLost = "Connection lost."
    override val stepLimitReached = "Stopped after the most actions one request allows."
    override val stopped = "Stopped."
    override val stoppedForTab = "Stopped when you switched tabs. Normal and private tabs have separate chats."

    override val actionReadPage = "Read the page"
    override val actionScrollUp = "Scroll up"
    override val actionScrollDown = "Scroll down"
    override val actionScreenshot = "Take a screenshot"
    override fun actionClick(label: String) = "Click '$label'"
    override fun actionType(label: String, text: String, submit: Boolean) =
        "Type '$text' into '$label'" + if (submit) " and submit" else ""
    override fun actionNavigate(target: String) = "Go to $target"
    override fun unnamedElement(ref: Int) = "element [$ref]"

    override val apiKeyTitle = "Anthropic API key"
    override val apiKeyNote = "Stored encrypted, on this device only."
    override val save = "Save"
    override val delete = "Delete"
    override val showKey = "Show key"
    override val hideKey = "Hide key"
    override val model = "Model"
    override val customModel = "Custom"
    override val modelId = "Model ID"
    override val searchEngine = "Search engine"
    override val naver = "Naver"
    override val language = "Language"
    override val languageSystem = "System"
    override val languageEnglish = "English"
    override val languageKorean = "한국어"
    override fun apiKeySaved(lastFour: String) = "Saved · ····$lastFour"

    override val openInApp = "Open in another app?"
    override val open = "Open"
    override val noAppForLink = "No app on this phone opens that link"

    override val desktopSite = "Desktop site"
    override val desktopSiteAuto = "Large screens"
    override val desktopSiteAlways = "Always"
    override val desktopSiteNever = "Never"

    override val translation = "Translation"
    override val autoTranslate = "Translate pages by itself"
    override val autoTranslateNote = "Text of pages that are in neither Korean nor English goes to the Anthropic API and comes back translated. It uses API credit. Private tabs wait for ⋮ → Translate page, and sign-in pages are left alone."
    override val translateTo = "Translate into"
    override val translatePage = "Translate page"
    override val showOriginal = "Show original"
    override val cancelTranslation = "Cancel translation"
    override fun translating(done: Int, total: Int) =
        if (total == 0) "Translating…" else "Translating… ${done * 100 / total}%"
    override val translatedTapForOriginal = "Translated. Show original"
    override val translationFailed = "Translation failed. Try again"
    override val partlyTranslated = "Some text could not be translated. Try again"
    override val translateTheRest = "Translate the rest"
    override val translateNeedsKey = "Add an API key in Settings to translate"
    override val openInNewTab = "Open in new tab"
    override val copyLink = "Copy link"
    override val protection = "Privacy"
    override val adBlock = "Block ads"
    override val adBlockNote = "uBlock Origin blocks ads and trackers"
    override val encryptedDns = "Encrypted DNS"
    override val encryptedDnsNote =
        "Looks up sites over HTTPS through Cloudflare, which gets past DNS blocking. Sites that support ECH also keep their name hidden while connecting."
    override val strictTracking = "Block trackers"
    override val strictTrackingNote =
        "Strict tracking protection blocks trackers, fingerprinting and cryptomining scripts, and keeps each site's cookies to that site"
    override val stripTracking = "Remove tracking tags from links"
    override val stripTrackingNote = "Takes tags such as utm_source and fbclid out of addresses before they open"
    override val httpsOnly = "HTTPS only"
    override val httpsOnlyNote = "Opens sites over an encrypted connection, and warns before opening one that has none"
    override val doNotTrack = "Ask sites not to track"
    override val doNotTrackNote = "Sends sites the Global Privacy Control signal. Private tabs always send it."
    override val privateTabs = "Private tabs by default"
    override val privateTabsNote =
        "New tabs keep no history, cookies or site data once closed. Sites you sign in to forget you when the app closes."
    override val newPrivateTab = "New private tab"
    override val newNormalTab = "New normal tab"
    override val privateTab = "Private tab"
    override val clearBrowsingData = "Clear history and cookies"
    override val clearBrowsingDataNote = "Clears cookies, site data and caches kept by normal tabs, and every tab's history"
    override val clearBrowsingDataQuestion = "Clear history and cookies?"
    override val clearBrowsingDataWarning = "You will be signed out of sites. Saved passwords and bookmarks stay."
    override val browsingDataCleared = "History and cookies cleared"
    override val httpsOnlyTitle = "This site has no secure connection"
    override val httpsOnlyBody =
        "%s cannot be opened over HTTPS. If you open it anyway, others on the same network can see or change what you send and receive."
    override val httpsOnlyBack = "Go back"
    override val httpsOnlyContinue = "Open anyway"

    override val update = "Update"
    override val checkForUpdates = "Check for updates"
    override val checkingForUpdates = "Checking…"
    override val upToDate = "You have the latest version"
    override val installingUpdate = "Opening the installer…"
    override val updateFailed = "The update didn't go through"
    override val retry = "Try again"
    override val updateMenu = "Update available"
    override val updateDebugNote = "Debug builds don't update themselves"
    override fun currentVersion(version: String) = "Version $version"
    override fun updateAvailable(version: String) = "Version $version is available"
    override fun downloadUpdate(megabytes: Int) = "Download and install ($megabytes MB)"
    override fun downloadingUpdate(percent: Int) = "Downloading… $percent%"

    override val importTitle = "Import from Chrome"
    override val importBookmarks = "Import bookmarks"
    override val importBookmarksNote = "An HTML file exported from Chrome"
    override val importBookmarksHelp =
        "In Chrome on a computer, open the bookmark manager, choose ⋮ > Export bookmarks, and move the file to this device."
    override val importPasswords = "Import passwords"
    override val importPasswordsNote = "A CSV file exported from Chrome"
    override val importPasswordsHelp = "Chrome Settings > Google Password Manager > Settings > Export passwords"
    override val savedPasswords = "Saved passwords"
    override val howToExport = "How to export"
    override val noBookmarksInFile = "No bookmarks in that file. Pick an HTML file exported from Chrome."
    override val notAPasswordCsv = "That is not a password CSV exported from Chrome."
    override val deleteCsvTitle = "Delete the CSV file"
    override val deleteCsvBody = "It holds your passwords unencrypted."
    override val ok = "OK"
    override fun importedBookmarks(added: Int, skipped: Int) =
        "Imported $added ${if (added == 1) "bookmark" else "bookmarks"}" + if (skipped > 0) " ($skipped skipped)" else ""
    override fun importedPasswords(added: Int, skipped: Int) =
        "Imported $added ${if (added == 1) "password" else "passwords"}" + if (skipped > 0) " ($skipped skipped)" else ""

    override val noBookmarks = "No bookmarks"
    override val newFolder = "New folder"
    override val folderName = "Folder name"
    override val renameFolder = "Rename folder"
    override val deleteFolder = "Delete folder"
    override fun deleteFolderQuestion(name: String) = "Delete “$name”?"
    override fun folderHolds(count: Int) = if (count == 1) "It holds 1 bookmark." else "It holds $count bookmarks."
    override val deleteBookmarksToo = "Delete bookmarks too"
    override val keepBookmarks = "Keep bookmarks"
    override val folderNameTaken = "A folder with that name is already here"
    override val folderDeleted = "Folder deleted"
    override val select = "Select"
    override val selectAll = "Select all"
    override fun selectedCount(count: Int) = "$count selected"
    override val moveToFolder = "Move to folder"
    override val move = "Move"
    override fun bookmarksDeleted(count: Int) = if (count == 1) "Bookmark deleted" else "$count bookmarks deleted"
    override val bookmarksMoved = "Moved"
    override val emptyFolder = "This folder is empty"
    override val showOnStartPage = "Show on start page"
    override val removeFromStartPage = "Remove from start page"
    override val editBookmark = "Edit bookmark"
    override val bookmarkTitle = "Name"
    override val folder = "Folder"
    override fun bookmarkCount(count: Int) = if (count == 1) "1 bookmark" else "$count bookmarks"
    override val moreActions = "More"
    override val bookmarkDeleted = "Bookmark deleted"
    override val undo = "Undo"
    override val confirmIdentity = "Confirm it's you with your screen lock."
    override val noSavedPasswords = "No saved passwords."
    override val noUsername = "No username"
    override val showPassword = "Show password"
    override val copyPassword = "Copy password"
    override val copied = "Copied"
    override val deletePasswordTitle = "Delete this password?"
    override val savePasswordTitle = "Save this password?"
    override val notNow = "Not now"
    override val chooseAccount = "Choose an account"

    override val backToOpener = "Back to the page that opened this"
    override val makeDefaultBrowser = "Make this the default browser"
    override val isDefaultBrowser = "This is the default browser"
    override val defaultBrowserNote = "Links in other apps open here."

    override val downloads = "Downloads"
    override val noDownloads = "Nothing downloaded yet"
    override val downloadSaved = "Saved to Download/AgenticBrowser"
    override val downloadFailed = "Download failed"
    override val noAppForFile = "No app on this phone opens this file"
    override val saveVideo = "Save video"
    override val actionSaveVideo = "Save the video on this page"
    override fun downloadStarted(name: String) = "Downloading $name"
    override fun downloadFinished(name: String) = "Saved $name"
    override fun downloadDidNotFinish(name: String) = "Could not download $name"
    override fun videoNumber(number: Int) = "Video $number"

    override fun asksForCamera(site: String) = "$site wants to use your camera"
    override fun asksForMicrophone(site: String) = "$site wants to use your microphone"
    override fun asksForCameraAndMicrophone(site: String) = "$site wants to use your camera and microphone"
    override fun asksForLocation(site: String) = "$site wants to know your location"
    override fun asksForStorage(site: String) = "$site wants to use its cookies and saved data"
    override fun asksForLocalNetwork(site: String) = "$site wants to reach devices on your network"
    override fun shownInside(site: String) = "Shown inside $site"
    override val frontCamera = "Front camera"
    override val backCamera = "Back camera"
    override fun cameraNumber(number: Int) = "Camera $number"
    override fun requestedByPart(site: String) = "$site, shown inside the page, made the request"
    override val blockLasts = "Once blocked, it is not asked again until you reload the page"
    override val permissionAllow = "Allow"
    override val permissionBlock = "Block"
    override val permissionOffInAndroid = "This is turned off for Agentic Browser in Android settings"

    override fun pageSays(site: String) = if (site.isEmpty()) "This page says" else "$site says"
    override val stopDialogs = "Stop this page's dialogs"
    override fun signInTo(site: String) = "Sign in to $site"
    override val username = "Username"
    override val password = "Password"
    override val signIn = "Sign in"
    override val signInFailed = "That username or password was not accepted"
    override val leavePageTitle = "Leave this page?"
    override val leavePageText = "Changes you made may not be saved."
    override val leave = "Leave"
    override val stay = "Stay"
    override val resendTitle = "Send the form again?"
    override val resendText = "This page is the answer to a form you sent. Reloading it sends the form again, which can repeat something like a payment."
    override val resend = "Send again"
    override fun popupBlocked(site: String) = "$site tried to open a new window"
    override val uploadFile = "Add a file"
    override val chooseFiles = "Choose from files"
    override val takePhoto = "Take a photo"
    override val recordVideo = "Record a video"
    override val chooseColor = "Choose a colour"
    override val hexColor = "Colour code"
    override val setTime = "Set the time"

    override val history = "History"
    override val noHistory = "Pages you open in normal tabs show up here. Private tabs leave nothing behind."
    override val searchHistory = "Search history"
    override fun noMatchesFor(query: String) = "Nothing in your history matches \u201c$query\u201d"
    override val clearHistory = "Clear history"
    override val clearHistoryQuestion = "Clear all of your history?"
    override val today = "Today"
    override val yesterday = "Yesterday"
    override fun dayHeading(date: java.time.LocalDate): String =
        date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", java.util.Locale.ENGLISH))
    override val deleteFromHistory = "Remove from history"
    override val findInPage = "Find in page"
    override fun findCount(current: Int, total: Int) = "$current/$total"
    override val previousMatch = "Previous match"
    override val nextMatch = "Next match"
    override val closeFind = "Close find"
    override val sharePage = "Share page"
    override val fullScreenHint = "Press back to leave full screen"
}

object Ko : Strings {
    override val replyLanguage = "Korean"

    override val searchHint = "검색어 또는 주소 입력"
    override val back = "뒤로"
    override val forward = "앞으로"
    override val reload = "새로고침"
    override val stopLoading = "로딩 중지"
    override val clear = "지우기"
    override val editAddress = "주소 편집"
    override val addBookmark = "북마크에 추가"
    override val removeBookmark = "북마크에서 삭제"
    override val menu = "메뉴"
    override val claudePanel = "Claude 패널"
    override val openChat = "대화 열기"
    override val newTab = "새 탭"
    override val bookmarks = "북마크"
    override val home = "홈"
    override val settings = "설정"
    override val closeTab = "탭 닫기"
    override val claudeWorking = "Claude가 작업 중"
    override val stop = "중지"
    override val suggestSummary = "이 페이지 요약해 줘"
    override val suggestPrice = "여기서 가격 찾아 줘"
    override fun tabCount(count: Int) = "탭 ${count}개"

    override val newChat = "새 대화"
    override val expandPanel = "전체 화면으로 키우기"
    override val shrinkPanel = "패널 줄이기"
    override val closePanel = "패널 접기"
    override val resizePanel = "끌어서 패널 크기 조절"
    override val send = "보내기"
    override val taskHint = "시킬 일 입력"
    override val working = "작업 중"
    override val confirmTitle = "진행할까요?"
    override val cancel = "취소"
    override val proceed = "진행"
    override val openSettings = "설정 열기"
    override val checkApiKey = "API 키를 확인하세요."
    override val connectionLost = "연결이 끊겼어요."
    override val stepLimitReached = "한 번에 할 수 있는 동작 수를 넘어 멈췄어요."
    override val stopped = "중지했어요."
    override val stoppedForTab = "탭을 옮겨서 멈췄어요. 일반 탭과 비공개 탭은 대화가 따로예요."

    override val actionReadPage = "페이지 읽기"
    override val actionScrollUp = "위로 스크롤"
    override val actionScrollDown = "아래로 스크롤"
    override val actionScreenshot = "화면 캡처"
    override fun actionClick(label: String) = "'$label' 클릭"
    override fun actionType(label: String, text: String, submit: Boolean) =
        "'$label'에 '$text' 입력" + if (submit) " 후 제출" else ""
    override fun actionNavigate(target: String) = "이동: $target"
    override fun unnamedElement(ref: Int) = "요소 [$ref]"

    override val apiKeyTitle = "Anthropic API 키"
    override val apiKeyNote = "이 기기에만 암호화해 저장해요."
    override val save = "저장"
    override val delete = "삭제"
    override val showKey = "키 보기"
    override val hideKey = "키 숨기기"
    override val model = "모델"
    override val customModel = "직접 입력"
    override val modelId = "모델 ID"
    override val searchEngine = "검색 엔진"
    override val naver = "네이버"
    override val language = "언어"
    override val languageSystem = "시스템"
    override val languageEnglish = "English"
    override val languageKorean = "한국어"
    override fun apiKeySaved(lastFour: String) = "저장됨 · ····$lastFour"

    override val openInApp = "다른 앱에서 열까요?"
    override val open = "열기"
    override val noAppForLink = "이 링크를 여는 앱이 없습니다"

    override val desktopSite = "데스크톱 사이트"
    override val desktopSiteAuto = "큰 화면에서"
    override val desktopSiteAlways = "항상"
    override val desktopSiteNever = "안 함"

    override val translation = "번역"
    override val autoTranslate = "페이지 자동 번역"
    override val autoTranslateNote = "한국어도 영어도 아닌 페이지의 글을 Anthropic API로 보내 번역합니다. API 사용료가 듭니다. 비공개 탭에서는 ⋮ → 페이지 번역을 눌러야 번역하고, 로그인 페이지는 건드리지 않습니다."
    override val translateTo = "번역할 언어"
    override val translatePage = "페이지 번역"
    override val showOriginal = "원문 보기"
    override val cancelTranslation = "번역 취소"
    override fun translating(done: Int, total: Int) =
        if (total == 0) "번역하는 중…" else "번역하는 중… ${done * 100 / total}%"
    override val translatedTapForOriginal = "번역됨. 원문 보기"
    override val translationFailed = "번역하지 못했습니다. 다시 시도"
    override val partlyTranslated = "일부를 번역하지 못했습니다. 다시 시도"
    override val translateTheRest = "나머지 번역"
    override val translateNeedsKey = "번역하려면 설정에서 API 키를 넣어 주세요"
    override val openInNewTab = "새 탭에서 열기"
    override val copyLink = "링크 복사"
    override val protection = "개인정보 보호"
    override val adBlock = "광고 차단"
    override val adBlockNote = "uBlock Origin으로 광고와 추적기를 막습니다"
    override val encryptedDns = "암호화 DNS"
    override val encryptedDnsNote =
        "Cloudflare를 거쳐 HTTPS로 주소를 조회해 DNS 차단을 지나갑니다. ECH를 지원하는 사이트는 접속할 때 이름도 가려집니다."
    override val strictTracking = "추적기 차단"
    override val strictTrackingNote =
        "엄격한 추적 방지로 추적기, 지문 수집, 암호화폐 채굴 스크립트를 막고, 사이트마다 쿠키를 따로 보관합니다"
    override val stripTracking = "링크 추적 꼬리표 제거"
    override val stripTrackingNote = "주소에 붙은 utm_source, fbclid 같은 값을 지우고 엽니다"
    override val httpsOnly = "HTTPS 전용"
    override val httpsOnlyNote = "암호화된 연결로 열고, 암호화를 지원하지 않는 사이트는 경고한 뒤에 엽니다"
    override val doNotTrack = "추적 거부 신호 보내기"
    override val doNotTrackNote = "사이트에 Global Privacy Control 신호를 보냅니다. 사생활 보호 탭은 항상 보냅니다."
    override val privateTabs = "사생활 보호 탭을 기본으로"
    override val privateTabsNote =
        "새 탭은 닫으면 방문 기록, 쿠키, 사이트 데이터를 남기지 않습니다. 로그인한 사이트도 앱을 닫으면 다시 로그인해야 합니다."
    override val newPrivateTab = "새 사생활 보호 탭"
    override val newNormalTab = "새 일반 탭"
    override val privateTab = "사생활 보호 탭"
    override val clearBrowsingData = "방문 기록과 쿠키 지우기"
    override val clearBrowsingDataNote = "일반 탭이 남긴 쿠키, 사이트 데이터, 캐시와 모든 탭의 방문 기록을 지웁니다"
    override val clearBrowsingDataQuestion = "방문 기록과 쿠키를 지울까요?"
    override val clearBrowsingDataWarning = "로그인한 사이트에서 로그아웃됩니다. 저장한 비밀번호와 북마크는 그대로입니다."
    override val browsingDataCleared = "방문 기록과 쿠키를 지웠습니다"
    override val httpsOnlyTitle = "암호화된 연결을 지원하지 않는 사이트입니다"
    override val httpsOnlyBody =
        "%s은(는) HTTPS로 열 수 없습니다. 그래도 열면 같은 네트워크에 있는 다른 사람이 주고받는 내용을 보거나 바꿀 수 있습니다."
    override val httpsOnlyBack = "돌아가기"
    override val httpsOnlyContinue = "그래도 열기"

    override val update = "업데이트"
    override val checkForUpdates = "업데이트 확인"
    override val checkingForUpdates = "확인하는 중…"
    override val upToDate = "최신 버전입니다"
    override val installingUpdate = "설치 화면을 여는 중…"
    override val updateFailed = "업데이트하지 못했습니다"
    override val retry = "다시 시도"
    override val updateMenu = "업데이트 있음"
    override val updateDebugNote = "디버그 빌드는 업데이트하지 않습니다"
    override fun currentVersion(version: String) = "버전 $version"
    override fun updateAvailable(version: String) = "새 버전 $version"
    override fun downloadUpdate(megabytes: Int) = "다운로드 후 설치 (${megabytes}MB)"
    override fun downloadingUpdate(percent: Int) = "다운로드 중… $percent%"

    override val importTitle = "Chrome에서 가져오기"
    override val importBookmarks = "북마크 가져오기"
    override val importBookmarksNote = "Chrome에서 내보낸 HTML 파일"
    override val importBookmarksHelp = "PC Chrome의 북마크 관리자에서 ⋮ > 북마크 내보내기로 만든 파일을 이 기기로 옮기세요."
    override val importPasswords = "비밀번호 가져오기"
    override val importPasswordsNote = "Chrome에서 내보낸 CSV 파일"
    override val importPasswordsHelp = "Chrome 설정 > Google 비밀번호 관리자 > 설정 > 비밀번호 내보내기"
    override val savedPasswords = "저장된 비밀번호"
    override val howToExport = "내보내는 방법"
    override val noBookmarksInFile = "북마크가 없는 파일이에요. Chrome에서 내보낸 HTML 파일을 골라 주세요."
    override val notAPasswordCsv = "Chrome에서 내보낸 비밀번호 CSV 파일이 아니에요."
    override val deleteCsvTitle = "CSV 파일을 삭제하세요"
    override val deleteCsvBody = "이 파일에는 비밀번호가 암호화되지 않은 채 들어 있어요."
    override val ok = "확인"
    override fun importedBookmarks(added: Int, skipped: Int) =
        "북마크 ${added}개를 가져왔어요" + if (skipped > 0) " (${skipped}개 건너뜀)" else ""
    override fun importedPasswords(added: Int, skipped: Int) =
        "비밀번호 ${added}개를 가져왔어요" + if (skipped > 0) " (${skipped}개 건너뜀)" else ""

    override val noBookmarks = "북마크가 없어요"
    override val newFolder = "새 폴더"
    override val folderName = "폴더 이름"
    override val renameFolder = "폴더 이름 바꾸기"
    override val deleteFolder = "폴더 삭제"
    override fun deleteFolderQuestion(name: String) = "‘$name’ 폴더를 삭제할까요?"
    override fun folderHolds(count: Int) = "안에 북마크 ${count}개가 있습니다."
    override val deleteBookmarksToo = "북마크도 삭제"
    override val keepBookmarks = "북마크는 남기기"
    override val folderNameTaken = "이곳에 같은 이름의 폴더가 이미 있습니다"
    override val folderDeleted = "폴더를 삭제했습니다"
    override val select = "선택"
    override val selectAll = "모두 선택"
    override fun selectedCount(count: Int) = "${count}개 선택됨"
    override val moveToFolder = "폴더로 옮기기"
    override val move = "옮기기"
    override fun bookmarksDeleted(count: Int) = "북마크 ${count}개를 삭제했습니다"
    override val bookmarksMoved = "옮겼습니다"
    override val emptyFolder = "이 폴더는 비어 있습니다"
    override val showOnStartPage = "시작 화면에 표시"
    override val removeFromStartPage = "시작 화면에서 빼기"
    override val editBookmark = "북마크 수정"
    override val bookmarkTitle = "이름"
    override val folder = "폴더"
    override fun bookmarkCount(count: Int) = "북마크 ${count}개"
    override val moreActions = "더보기"
    override val bookmarkDeleted = "북마크를 삭제했어요"
    override val undo = "실행 취소"
    override val confirmIdentity = "화면 잠금으로 본인 확인을 해 주세요."
    override val noSavedPasswords = "저장된 비밀번호가 없어요."
    override val noUsername = "아이디 없음"
    override val showPassword = "비밀번호 보기"
    override val copyPassword = "비밀번호 복사"
    override val copied = "복사했어요"
    override val deletePasswordTitle = "이 비밀번호를 삭제할까요?"
    override val savePasswordTitle = "비밀번호를 저장할까요?"
    override val notNow = "저장 안 함"
    override val chooseAccount = "로그인할 계정 선택"

    override val backToOpener = "원래 페이지로"
    override val makeDefaultBrowser = "기본 브라우저로 설정"
    override val isDefaultBrowser = "기본 브라우저로 설정됨"
    override val defaultBrowserNote = "다른 앱에서 누른 링크가 여기서 열립니다."

    override val downloads = "다운로드"
    override val noDownloads = "받은 파일이 없습니다"
    override val downloadSaved = "Download/AgenticBrowser에 저장했습니다"
    override val downloadFailed = "받지 못했습니다"
    override val noAppForFile = "이 파일을 여는 앱이 없습니다"
    override val saveVideo = "영상 저장"
    override val actionSaveVideo = "이 페이지의 영상 저장"
    override fun downloadStarted(name: String) = "받는 중: $name"
    override fun downloadFinished(name: String) = "저장함: $name"
    override fun downloadDidNotFinish(name: String) = "받지 못함: $name"
    override fun videoNumber(number: Int) = "영상 $number"

    override fun asksForCamera(site: String) = "${site}에서 카메라를 사용하려고 합니다"
    override fun asksForMicrophone(site: String) = "${site}에서 마이크를 사용하려고 합니다"
    override fun asksForCameraAndMicrophone(site: String) = "${site}에서 카메라와 마이크를 사용하려고 합니다"
    override fun asksForLocation(site: String) = "${site}에서 내 위치를 확인하려고 합니다"
    override fun asksForStorage(site: String) = "${site}에서 쿠키와 저장된 데이터를 사용하려고 합니다"
    override fun asksForLocalNetwork(site: String) = "${site}에서 내 네트워크의 기기에 접근하려고 합니다"
    override fun shownInside(site: String) = "${site} 페이지 안에 표시된 내용입니다"
    override val frontCamera = "전면 카메라"
    override val backCamera = "후면 카메라"
    override fun cameraNumber(number: Int) = "카메라 $number"
    override fun requestedByPart(site: String) = "페이지 안에 표시된 ${site}의 요청입니다"
    override val blockLasts = "차단하면 새로고침할 때까지 다시 묻지 않습니다"
    override val permissionAllow = "허용"
    override val permissionBlock = "차단"
    override val permissionOffInAndroid = "안드로이드 설정에서 이 앱의 권한이 꺼져 있습니다"

    override fun pageSays(site: String) = if (site.isEmpty()) "이 페이지의 메시지" else "${site}의 메시지"
    override val stopDialogs = "이 페이지 대화 상자 그만 보기"
    override fun signInTo(site: String) = "${site}에 로그인"
    override val username = "사용자 이름"
    override val password = "비밀번호"
    override val signIn = "로그인"
    override val signInFailed = "사용자 이름이나 비밀번호가 맞지 않습니다"
    override val leavePageTitle = "이 페이지에서 나갈까요?"
    override val leavePageText = "입력한 내용이 저장되지 않을 수 있습니다."
    override val leave = "나가기"
    override val stay = "머무르기"
    override val resendTitle = "양식을 다시 보낼까요?"
    override val resendText = "이 페이지는 보낸 양식의 결과입니다. 새로고침하면 양식을 다시 보내서 결제 같은 일이 한 번 더 일어날 수 있습니다."
    override val resend = "다시 보내기"
    override fun popupBlocked(site: String) = "${site}에서 새 창을 열려고 했습니다"
    override val uploadFile = "파일 추가"
    override val chooseFiles = "파일에서 선택"
    override val takePhoto = "사진 찍기"
    override val recordVideo = "동영상 찍기"
    override val chooseColor = "색 선택"
    override val hexColor = "색상 코드"
    override val setTime = "시간 설정"

    override val history = "방문 기록"
    override val noHistory = "일반 탭에서 연 페이지가 여기에 표시됩니다. 비공개 탭은 기록을 남기지 않습니다."
    override val searchHistory = "방문 기록 검색"
    override fun noMatchesFor(query: String) = "\u201c$query\u201d에 맞는 기록이 없습니다"
    override val clearHistory = "방문 기록 삭제"
    override val clearHistoryQuestion = "방문 기록을 모두 지울까요?"
    override val today = "오늘"
    override val yesterday = "어제"
    override fun dayHeading(date: java.time.LocalDate): String =
        date.format(java.time.format.DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", java.util.Locale.KOREAN))
    override val deleteFromHistory = "기록에서 삭제"
    override val findInPage = "페이지에서 찾기"
    override fun findCount(current: Int, total: Int) = "$current/$total"
    override val previousMatch = "이전 결과"
    override val nextMatch = "다음 결과"
    override val closeFind = "찾기 닫기"
    override val sharePage = "페이지 공유"
    override val fullScreenHint = "뒤로 가기를 누르면 전체 화면에서 나갑니다"
}
