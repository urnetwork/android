package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The web pay flavors' pay page web view (PayPageWebView.kt) hands control
// back only from the pay pages' own document and loads only what the sdk's
// pay web view rules allow (sdk pay_web_view.go).
//
// Its client took the return url from any document the view or a window it
// opened had reached (a bank's page, any page a link led to) and let every
// other navigation load. These read the Kotlin, which can't run here, with its
// comments blanked:
//   - every navigation of the page and of its windows asks
//     Sdk.payWebViewNavigationFor with the document showing and whether it is
//     a link the reader followed in the page itself; only a hand-back from the
//     pay pages' document reaches onReturn, only a load is let through, and a
//     link off the pay pages goes to the system browser only when the sdk
//     takes it as a web or mail link;
//   - no app source adds a bridge into the app (a JavaScript interface or a
//     web message listener) that a frame or a page could speak through, but
//     for the hidden web view that runs a person's Go apps (GoAppWebView.kt),
//     which loads the sdk's one page, in a process of its own, and nothing
//     else: it has one listener, held to that here.
// Run: GOWORK=off go test -count=1 test-pay-webview-origin_test.go

const (
	payWebViewOriginView = "app/app/src/webPay/java/com/bringyour/network/ui/upgrade/PayPageWebView.kt"
	payWebViewOriginSrc  = "app/app/src"
	payWebViewOriginGo   = "main/java/com/bringyour/network/goapp/GoAppWebView.kt"
)

func payWebViewOriginRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// Kotlin source with its comments blanked, every run of white space one space.
func payWebViewOriginKotlin(source string) string {
	source = regexp.MustCompile(`(?s)/\*.*?\*/`).ReplaceAllString(source, " ")
	lines := strings.Split(source, "\n")
	for i, line := range lines {
		if at := strings.Index(line, "//"); 0 <= at && !strings.Contains(line[:at], `"`) {
			lines[i] = line[:at]
		}
	}
	return strings.Join(strings.Fields(strings.Join(lines, "\n")), " ")
}

func payWebViewOriginInOrder(t *testing.T, where string, code string, wants ...string) {
	t.Helper()
	at := 0
	for _, want := range wants {
		next := strings.Index(code[at:], want)
		if next < 0 {
			if strings.Contains(code, want) {
				t.Errorf("%s: out of order: %s", where, want)
			} else {
				t.Errorf("%s: missing: %s", where, want)
			}
			return
		}
		at += next + len(want)
	}
}

func TestPayPageWebViewHandsBackOnlyFromThePayPagesDocument(t *testing.T) {
	data, err := os.ReadFile(filepath.Join(payWebViewOriginRoot(t), payWebViewOriginView))
	if err != nil {
		t.Fatal(err)
	}
	code := payWebViewOriginKotlin(string(data))

	at := strings.Index(code, "override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {")
	if at < 0 {
		t.Fatalf("%s: no shouldOverrideUrlLoading", payWebViewOriginView)
	}
	client := code[at:]
	payWebViewOriginInOrder(t, "the client's shouldOverrideUrlLoading", client,
		"val navigation = request ?: return true",
		"val uri = navigation.url?.toString() ?: return true",
		`val document = if (navigation.isForMainFrame) view?.url ?: "" else ""`,
		"val userLink = !window && navigation.isForMainFrame && navigation.hasGesture() && !navigation.isRedirect",
		"return when (Sdk.payWebViewNavigationFor(uri, document, userLink)) {",
		"Sdk.PayWebViewNavigationLoad -> false",
		"Sdk.PayWebViewNavigationHandBack -> { if (uri.startsWith(returnUrl)) { onReturn() } true }",
		"Sdk.PayWebViewNavigationSystemBrowser -> { openInBrowser(view, navigation.url) true }",
		"else -> true")
	// the system browser takes only what the sdk calls a web or mail link,
	// and only an app that takes browsable links
	at = strings.Index(code, "private fun openInBrowser(view: WebView?, uri: Uri) {")
	if at < 0 {
		t.Fatalf("%s: no openInBrowser", payWebViewOriginView)
	}
	payWebViewOriginInOrder(t, "openInBrowser", code[at:],
		"if (!Sdk.isPayWebViewSystemBrowserUri(uri.toString())) { return }",
		"val intent = Intent(Intent.ACTION_VIEW, uri) .addCategory(Intent.CATEGORY_BROWSABLE)",
		"context.startActivity(intent)")
	for _, want := range []string{"ACTION_VIEW", "startActivity(", "openInBrowser(view, "} {
		if n := strings.Count(code, want); n != 1 {
			t.Errorf("%s: %d of %s, want 1 (the system browser's one way in)", payWebViewOriginView, n, want)
		}
	}
	// the return url alone never hands back
	if strings.Contains(code, "if (url.toString().startsWith(returnUrl)) { onReturn()") {
		t.Errorf("%s: still hands back on the return url from any document", payWebViewOriginView)
	}
	// the page and each window it opens are held to the rules
	for _, want := range []string{
		"webViewClient = ReturnClient(returnUrl, returnOnce, window = false)",
		"popup.webViewClient = ReturnClient(returnUrl, returnOnce, window = true)",
	} {
		if !strings.Contains(code, want) {
			t.Errorf("%s: missing %s", payWebViewOriginView, want)
		}
	}
	if n := strings.Count(code, "webViewClient = "); n != 2 {
		t.Errorf("%s sets %d web view clients, want 2 (the page and its window)", payWebViewOriginView, n)
	}
	// no file or content access in either
	for _, want := range []string{"allowFileAccess = false", "allowContentAccess = false"} {
		if !strings.Contains(code, want) {
			t.Errorf("%s: missing %s", payWebViewOriginView, want)
		}
	}
}

// The web view of the Go apps speaks by messages (sidecar DESIGN-COMPUTE.md
// section 58, CO-194). Its one listener takes any origin, as the page's is
// opaque, so what keeps others from it is that no other page and no frame
// loads there, and that its process has nothing of the app to give.
func TestTheGoAppsWebViewHearsOnlyItsOwnPage(t *testing.T) {
	data, err := os.ReadFile(filepath.Join(payWebViewOriginRoot(t), payWebViewOriginSrc, payWebViewOriginGo))
	if err != nil {
		t.Fatal(err)
	}
	code := payWebViewOriginKotlin(string(data))
	// a frame in the page is not heard
	payWebViewOriginInOrder(t, "the Go apps' listener", code,
		`WebViewCompat.addWebMessageListener(webView, "urEngine", setOf("*")) { _, message, _, isMainFrame, replyProxy ->`,
		"if (isMainFrame && !gone) { reply = replyProxy receive(bytesOf(message)) } }",
		"webView.loadUrl(PAGE_URL)")
	// one page loads, given by the app, with no origin; every other address is refused, and none is followed
	payWebViewOriginInOrder(t, "the Go apps' web view client", code,
		"private inner class PageClient : WebViewClient() {",
		`val isPage = request.isForMainFrame && request.method == "GET" && request.url.toString() == PAGE_URL`,
		`return if (isPage) response(200, "OK", page) else response(403, "Forbidden", ByteArray(0))`,
		"override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true")
	for want, count := range map[string]int{
		"addWebMessageListener(":                               1,
		".loadUrl(":                                            1,
		"WebView(context)":                                     1,
		".webViewClient = ":                                    1,
		"webView.webViewClient = PageClient()":                 1,
		"settings.blockNetworkLoads = true":                    1,
		"settings.allowFileAccess = false":                     1,
		"settings.allowContentAccess = false":                  1,
		"settings.setSupportMultipleWindows(false)":            1,
		`"Content-Security-Policy" to "sandbox allow-scripts"`: 1,
		".loadData":          0,
		"evaluateJavascript": 0,
		"allow-same-origin":  0,
		"MainApplication":    0,
		"com.bringyour.sdk":  0,
	} {
		if n := strings.Count(code, want); n != count {
			t.Errorf("%s has %q %d times, want %d", payWebViewOriginGo, want, n, count)
		}
	}

	manifest, err := os.ReadFile(filepath.Join(payWebViewOriginRoot(t), payWebViewOriginSrc, "main/AndroidManifest.xml"))
	if err != nil {
		t.Fatal(err)
	}
	service := regexp.MustCompile(`<service\s[^>]*"\.goapp\.GoAppEngineService"[^>]*>`).FindString(string(manifest))
	for _, want := range []string{`android:exported="false"`, `android:process=":goapp"`} {
		if !strings.Contains(service, want) {
			t.Errorf("the Go apps' service lacks %s: %q", want, service)
		}
	}
}

func TestNoWebViewHasABridgeIntoTheApp(t *testing.T) {
	bridge := regexp.MustCompile(`\b(addJavascriptInterface|addWebMessageListener|@JavascriptInterface|createWebMessageChannel|postWebMessage)\b`)
	root := filepath.Join(payWebViewOriginRoot(t), payWebViewOriginSrc)
	sources := 0
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		relative, _ := filepath.Rel(root, path)
		set, _, _ := strings.Cut(filepath.ToSlash(relative), "/")
		if entry.IsDir() && (strings.HasPrefix(set, "test") || strings.HasPrefix(set, "androidTest")) {
			// the tests name what the app must not have, and are not shipped
			return filepath.SkipDir
		}
		if entry.IsDir() || !(strings.HasSuffix(path, ".kt") || strings.HasSuffix(path, ".java")) {
			return nil
		}
		sources++
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		for _, match := range bridge.FindAllString(payWebViewOriginKotlin(string(data)), -1) {
			if filepath.ToSlash(relative) == payWebViewOriginGo && match == "addWebMessageListener" {
				// its one listener is held by TestTheGoAppsWebViewHearsOnlyItsOwnPage
				continue
			}
			t.Errorf("%s: %s gives a page a way into the app", relative, match)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if sources < 100 {
		t.Fatalf("read %d sources under %s, expected the app's", sources, payWebViewOriginSrc)
	}
}
