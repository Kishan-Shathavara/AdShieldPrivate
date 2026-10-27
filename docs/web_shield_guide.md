# Auto-Closing Browser Pop-up & Redirect Shield: Implementation Guide

This guide documents the implementation of the **Auto-Closing Browser Pop-up & Redirect Shield** in AdShield Private.

---

## 1. Feature Architecture

The system coordinates three core components:
1. **`ProtectedWebSettings`:** Hardens the `WebView`, enabling multi-window callback dispatch while enforcing strict gesture requirements.
2. **`TabManager`:** Oversees tab creation, tracks provisional (hidden) tabs, executes ghost-tab watchdog timers, and enforces a memory-leak-free teardown sequence.
3. **`ShieldWebChromeClient` & `ShieldWebViewClient`:** Intercepts window spawn requests (`onCreateWindow`), analyzes destination URLs and multi-hop redirect chains (`shouldOverrideUrlLoading`), and executes immediate tab closure on ad detection or sinkholes secondary resources (`shouldInterceptRequest`).

---

## 2. Step-by-Step Implementation Details

### Step 1: Secure WebSettings Initialization
Located in `app/src/main/java/com/kishan/adshield/browser/ProtectedWebSettings.kt`:
- `setSupportMultipleWindows(true)`: Tells WebView to route `target="_blank"` and `window.open()` to `WebChromeClient.onCreateWindow`.
- `javaScriptCanOpenWindowsAutomatically = false`: Disallows scripts from opening windows without user gestures.
- `mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW`: Enforces HTTPS integrity.

### Step 2: Provisional Tab Lifecycle & Watchdog
Located in `app/src/main/java/com/kishan/adshield/browser/TabManager.kt`:
- **Provisional Tabs:** Newly created pop-ups start in a background/provisional state.
- **3.5s Watchdog Timer:** If a provisional tab is created with `about:blank` and no navigation occurs within 3500ms, the watchdog auto-closes the stale ghost tab.
- **Safe Teardown Pipeline:**
  ```kotlin
  webView.stopLoading()
  (webView.parent as? ViewGroup)?.removeView(webView)
  webView.webViewClient = WebViewClient()
  webView.webChromeClient = WebChromeClient()
  webView.clearHistory()
  webView.loadUrl("about:blank")
  webView.onPause()
  webView.removeAllViews()
  webView.destroy()
  ```

### Step 3: Multi-Window Interception
Located in `app/src/main/java/com/kishan/adshield/browser/ShieldWebChromeClient.kt`:
- Intercepts `onCreateWindow`: Allocates a provisional tab via `tabManager.createProvisionalTab(parentTabId)`.
- Connects the new `WebView` to `WebViewTransport` so the engine receives subsequent navigation events.

### Step 4: URL Analysis, Auto-Close & Subresource Sinkholing
Located in `app/src/main/java/com/kishan/adshield/browser/ShieldWebViewClient.kt`:
- **Main-Frame Navigations (`shouldOverrideUrlLoading`):**
  - Evaluates domain against `BlocklistManager` (48k+ pop-up rules, seed domains) and `AdHeuristic`.
  - **Provisional Pop-up Tab Hit:** Immediately calls `tabManager.closeTab(tabId, reason, url)` and returns `true`. The tab closes before the user is interrupted.
  - **Same-Window Redirect Hijack Hit:** Calls `view.stopLoading()` and `if (view.canGoBack()) view.goBack()`.
- **Secondary Subresources (`shouldInterceptRequest`):**
  - If a blocked domain is detected on an image, script, or iframe (`isForMainFrame == false`), returns an empty 200 OK `WebResourceResponse` (sinkhole) without closing the page.

### Step 5: In-App Browser Sandbox & HUD
Located in `app/src/main/java/com/kishan/adshield/browser/WebShieldActivity.kt`:
- Offers an interactive browsing environment with navigation controls and a tab counter badge.
- Displays a floating HUD pill / Snackbar whenever a pop-up tab is auto-closed.
- Provides test triggers (`simulatePopupAd` and `simulateCleanTab`) to verify shield efficacy.

---

## 3. Verification & Testing

Unit tests in `app/src/test/java/com/kishan/adshield/browser/RedirectShieldLogicTest.kt` validate:
1. High-frequency pop-up and redirect ad networks (`admaven`, `trafficjunky`, `rollerads`, `richpush`, etc.) trigger immediate block decisions.
2. Dynamic heuristic redirect patterns (`onclickalgo`, `zeroredirect`, `popunder`) are flagged.
3. Legitimate websites (`wikipedia.org`, `github.com`, `kotlinlang.org`) are preserved.
4. Multi-hop redirect chains correctly trigger tab termination when the final hop lands on an ad network.
5. Subresource vs. main-frame actions are segregated (sinkhole vs. tab auto-close).
