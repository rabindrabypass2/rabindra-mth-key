package com.rabindra.mthkey;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final String TARGET_URL = "https://mthteam.com/getkey";

    // Bookmarklet loader for King Key with logo worker
    private static final String KINGKEY_LOGO_LOADER =
            "(()=>{" +
            "  try {" +
            "    var t=(document.title||'').toLowerCase();" +
            "    var b=document.body?(document.body.innerText||''):'';" +
            "    if(t.indexOf('just a moment')!==-1||b.indexOf('Performing security verification')!==-1||document.querySelector('#challenge-form'))return;" +
            "    if(document.getElementById('my-name-banner'))return;" +
            "    if(document.querySelector('script[src*=\"rabindrakingkey.rabindra1v1.workers.dev\"]'))return;" +
            "    var s=document.createElement('script');" +
            "    s.src='https://rabindrakingkey.rabindra1v1.workers.dev/?host='+encodeURIComponent(location.hostname);" +
            "    (document.head||document.documentElement).appendChild(s);" +
            "  } catch(e) {}" +
            "})();";

    private WebView webView;
    private Button btnReload;
    private Button btnBookmark;
    private TextView tvStatus;
    private ProgressBar progressBar;
    private String chromeSpoofJs = "";
    private boolean mainFrameError = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingInjectRunnable;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnReload = findViewById(R.id.btn_reload);
        btnBookmark = findViewById(R.id.btn_bookmark);
        tvStatus = findViewById(R.id.tv_status);
        progressBar = findViewById(R.id.progress_bar);
        webView = findViewById(R.id.webview);

        webView.setBackgroundColor(Color.WHITE);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        String cleanUa = getRealWebViewCleanUa();
        chromeSpoofJs = buildChromeSpoofJs(cleanUa);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccess(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setUserAgentString(cleanUa);

        // Strip X-Requested-With so servers do not see Android WebView package name
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, Collections.emptySet());
        }

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                if (resultMsg == null || view == null) return false;
                final WebView tempWebView = new WebView(view.getContext());
                final boolean[] handled = new boolean[]{false};
                tempWebView.setWebViewClient(new WebViewClient() {
                    private void routeOnce(String u) {
                        if (handled[0] || u == null || u.isEmpty() || "about:blank".equals(u)) return;
                        handled[0] = true;
                        handlePopupUrl(u);
                        tempWebView.stopLoading();
                        tempWebView.destroy();
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        String u = req != null && req.getUrl() != null ? req.getUrl().toString() : "";
                        routeOnce(u);
                        return true;
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, String u) {
                        routeOnce(u);
                        return true;
                    }

                    @Override
                    public void onPageStarted(WebView v, String u, Bitmap favicon) {
                        routeOnce(u);
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(tempWebView);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                } else {
                    progressBar.setVisibility(View.GONE);
                }
                if (newProgress >= 5) {
                    injectChromeSpoof(view);
                }
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, JsPromptResult result) {
                result.confirm();
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @SuppressLint("WebViewClientOnReceivedSslError")
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler sslHandler, SslError error) {
                sslHandler.proceed();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request != null && request.getUrl() != null ? request.getUrl().toString() : "";
                return handleUrl(view, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(view, url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                cancelPendingInject();
                if (url != null && !"about:blank".equals(url)) {
                    mainFrameError = false;
                    setStatus("#FFA500", "Loading " + extractHost(url));
                    injectChromeSpoof(view);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame()) {
                    mainFrameError = true;
                    cancelPendingInject();
                    String failing = request.getUrl() != null ? request.getUrl().toString() : "";
                    setStatus("#FF5252", "Error: " + extractHost(failing));
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progressBar.setVisibility(View.GONE);
                cancelPendingInject();
                if (url == null || "about:blank".equals(url) || mainFrameError) {
                    return;
                }
                injectChromeSpoof(view);
                String host = extractHost(url);
                if (isScriptSkippedHost(host)) {
                    setStatus("#00E676", host);
                    return;
                }
                setStatus("#00E676", host);
                final String finishedUrl = url;
                runKingKeyScript(false);
                pendingInjectRunnable = () -> {
                    if (webView == null || mainFrameError) return;
                    String cur = webView.getUrl();
                    if (cur != null && cur.equals(finishedUrl) && !isScriptSkippedHost(extractHost(cur))) {
                        runKingKeyScript(false);
                    }
                };
                handler.postDelayed(pendingInjectRunnable, 1500);
            }
        });

        btnReload.setOnClickListener(v -> {
            if (webView != null) {
                String current = webView.getUrl();
                if (current == null || current.isEmpty() || "about:blank".equals(current)) {
                    webView.loadUrl(TARGET_URL);
                } else {
                    webView.reload();
                }
            }
        });

        btnReload.setOnLongClickListener(v -> {
            if (webView != null) {
                setStatus("#FFA500", "Home...");
                webView.loadUrl(TARGET_URL);
                Toast.makeText(this, "Loading " + TARGET_URL, Toast.LENGTH_SHORT).show();
            }
            return true;
        });

        btnBookmark.setOnClickListener(v -> {
            String host = extractHost(webView != null ? webView.getUrl() : "");
            if (isScriptSkippedHost(host)) {
                Toast.makeText(this, "Protected host: script skipped on " + host, Toast.LENGTH_SHORT).show();
                return;
            }
            runKingKeyScript(true);
            Toast.makeText(this, "Script executed", Toast.LENGTH_SHORT).show();
        });

        setStatus("#FFA500", "Loading...");
        webView.loadUrl(TARGET_URL);
    }

    private String getRealWebViewChromeVersion() {
        try {
            String defUa = WebSettings.getDefaultUserAgent(this);
            Matcher m = Pattern.compile("Chrome/(\\d+\\.\\d+\\.\\d+\\.\\d+)").matcher(defUa);
            if (m.find()) return m.group(1);
        } catch (Exception ignored) {}
        return "131.0.6778.135";
    }

    private String getRealWebViewCleanUa() {
        try {
            String baseUa = WebSettings.getDefaultUserAgent(this);
            return baseUa.replace("; wv", "").replaceAll("Version/\\d+\\.\\d+\\s*", "").replaceAll("\\s{2,}", " ").trim();
        } catch (Exception ignored) {}
        return "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36";
    }

    private String buildChromeSpoofJs(String cleanUa) {
        String realVer = getRealWebViewChromeVersion();
        String majorVer = realVer.contains(".") ? realVer.substring(0, realVer.indexOf('.')) : "131";
        String androidVer = String.valueOf(Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "14").replace("'", "");
        String model = (Build.MODEL != null ? Build.MODEL : "Pixel 8").replace("'", "");
        // No global names or text containing detector keywords (avoid triggering external page keyword scans)
        return "(function(){" +
                "try{" +
                "var _locP=(location.pathname||'').toLowerCase(),_locH=(location.hostname||'').toLowerCase(),_docT=(document.title||'').toLowerCase(),_bodyT=(document.body&&document.body.innerText)?document.body.innerText.toLowerCase():'';" +
                "var _isCf=_locP.indexOf('/cdn-cgi/')!==-1||_locH.indexOf('cloudflare.com')!==-1||_docT.indexOf('just a moment')!==-1||_bodyT.indexOf('performing security verification')!==-1||!!document.querySelector('#challenge-form,#turnstile-wrapper,script[src*=\"/cdn-cgi/challenge-platform/\"]');" +
                "if(!window.chrome){" +
                "window.chrome={" +
                "runtime:{id:undefined,connect:function(){},sendMessage:function(){},onMessage:{addListener:function(){}}}," +
                "loadTimes:function(){return{requestTime:0,startLoadTime:0,commitLoadTime:0,finishDocumentLoadTime:0,finishLoadTime:0,firstPaintTime:0,navigationType:'Other',wasFetchedViaSpdy:false,wasNpnNegotiated:false,npnNegotiatedProtocol:'',wasAlternateProtocolAvailable:false,connectionInfo:'http/1.1'};}," +
                "csi:function(){return{startE:Date.now(),onloadT:Date.now(),pageT:0,tran:15};}," +
                "app:{isInstalled:false,getDetails:function(){},getIsInstalled:function(){},installState:function(){},runningState:function(){return 'cannot_run';}},tabs:{}" +
                "};}" +
                "if(typeof window.Notification==='undefined'){window.Notification=function(){};window.Notification.permission='default';window.Notification.requestPermission=function(){return Promise.resolve('default');};}" +
                "if(_isCf||window.__fp_applied)return;" +
                "window.__fp_applied=true;" +
                "var _nativeMap=typeof WeakMap!=='undefined'?new WeakMap():null;" +
                "var _origToStr=Function.prototype.toString;" +
                "function _maskFn(fn,name){if(_nativeMap)_nativeMap.set(fn,'function '+(name||'')+'() { [native code] }');return fn;}" +
                "if(_nativeMap){var _patToStr=function toString(){return _nativeMap.has(this)?_nativeMap.get(this):_origToStr.call(this);};_nativeMap.set(_patToStr,_origToStr.call(_origToStr));Function.prototype.toString=_patToStr;}" +
                "if(navigator.webdriver===true){try{Object.defineProperty(navigator,'webdriver',{get:_maskFn(function(){return false;},'get webdriver'),configurable:true});}catch(e){}}" +
                "try{var _uad={brands:[{brand:'Chromium',version:'" + majorVer + "'},{brand:'Google Chrome',version:'" + majorVer + "'},{brand:'Not?A_Brand',version:'99'}],mobile:true,platform:'Android',getHighEntropyValues:_maskFn(function(hints){return Promise.resolve({brands:this.brands,mobile:true,platform:'Android',platformVersion:'" + androidVer + "',model:'" + model + "',uaFullVersion:'" + realVer + "',architecture:'',bitness:'',wow64:false});},'getHighEntropyValues'),toJSON:_maskFn(function(){return{brands:this.brands,mobile:true,platform:'Android'};},'toJSON')};Object.defineProperty(navigator,'userAgentData',{get:_maskFn(function(){return _uad;},'get userAgentData'),configurable:true});}catch(e){}" +
                "try{if(!navigator.plugins||navigator.plugins.length===0){Object.defineProperty(navigator,'plugins',{get:_maskFn(function(){var a=[{name:'Chrome PDF Plugin',filename:'internal-pdf-viewer',description:'Portable Document Format'},{name:'Chrome PDF Viewer',filename:'mhjfbmdgcfjbbpaeojofohoefgiehjai',description:''}];a.refresh=function(){};return a;},'get plugins'),configurable:true});}}catch(e){}" +
                "}catch(ex){}" +
                "})();";
    }

    private void injectChromeSpoof(WebView view) {
        if (view != null && !chromeSpoofJs.isEmpty()) {
            view.evaluateJavascript(chromeSpoofJs, null);
        }
    }

    private void cancelPendingInject() {
        if (pendingInjectRunnable != null) {
            handler.removeCallbacks(pendingInjectRunnable);
            pendingInjectRunnable = null;
        }
    }

    private boolean isScriptSkippedHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals("mthteam.com") || lower.endsWith(".mthteam.com");
    }

    private boolean isKnownRogueAdUrl(String url) {
        if (url == null) return false;
        String l = url.toLowerCase(Locale.ROOT);
        return l.contains("omg10.com") || l.contains("popads")
                || l.contains("adsterra") || l.contains("monetag")
                || l.contains("exoclick") || l.contains("hilltopads")
                || l.contains("propellerads") || l.contains("clickadu")
                || l.contains("trafficjunky");
    }

    private boolean handleUrl(WebView view, String url) {
        if (url == null || url.isEmpty() || isKnownRogueAdUrl(url)) {
            return true;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://t.me/") || lower.startsWith("http://t.me/") || lower.startsWith("tg://")) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                return true;
            } catch (Exception ignored) {
                return true;
            }
        }
        if (lower.startsWith("intent://")) {
            try {
                Intent intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                String fallbackUrl = intent.getStringExtra("browser_fallback_url");
                if (fallbackUrl != null && !fallbackUrl.isEmpty()) {
                    view.loadUrl(fallbackUrl);
                    return true;
                }
            } catch (Exception ignored) {}
            try {
                String raw = url.substring("intent://".length());
                int hashIdx = raw.indexOf("#Intent;");
                if (hashIdx != -1) raw = raw.substring(0, hashIdx);
                String scheme = lower.contains("scheme=http;") ? "http" : "https";
                if (!raw.isEmpty()) {
                    view.loadUrl(scheme + "://" + raw);
                    return true;
                }
            } catch (Exception ignored) {}
            return true;
        }
        return !(lower.startsWith("http://") || lower.startsWith("https://"));
    }

    private void handlePopupUrl(String url) {
        if (webView == null || url == null || url.isEmpty()) return;
        if (!handleUrl(webView, url)) {
            webView.loadUrl(url);
        }
    }

    private void runKingKeyScript(boolean manual) {
        if (webView == null) return;
        String payload = manual
                ? "(()=>{var s=document.createElement('script');s.src='https://rabindrakingkey.rabindra1v1.workers.dev/?host='+encodeURIComponent(location.hostname);(document.head||document.documentElement).appendChild(s);})();"
                : KINGKEY_LOGO_LOADER;
        webView.evaluateJavascript(payload, value -> {
            if (manual) {
                setStatus("#00E676", "Ran -> " + extractHost(webView.getUrl()));
            }
        });
    }

    private void setStatus(String hexColor, String text) {
        if (tvStatus != null) {
            tvStatus.setTextColor(Color.parseColor(hexColor));
            tvStatus.setText(text);
        }
    }

    private String extractHost(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            String host = Uri.parse(url).getHost();
            return host != null ? host : url;
        } catch (Exception e) {
            return url;
        }
    }

    @Override
    protected void onDestroy() {
        cancelPendingInject();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }
}
