package com.dungeon.descent

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * Reads the old Android app's save off this phone (WebSaveImporter.swift).
 *
 * The Capacitor app kept everything in IndexedDB ("dd_game_db", table "kv")
 * for the page at https://localhost, with a backup of some keys in
 * localStorage. That storage belongs to this app (same package), so a hidden
 * web view loading a tiny page at the same address can open it and hand the
 * keys over. Nothing is changed or deleted on the web side.
 */
class WebSaveImporter(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var view: WebView? = null
    private var done: ((Map<String, String>) -> Unit)? = null

    /** Calls back on the main thread with every "dd_" key found (empty if there's no old save). */
    @SuppressLint("SetJavaScriptEnabled")
    fun read(callback: (Map<String, String>) -> Unit) {
        if (!Online.enabled) { callback(emptyMap()); return }
        done = callback
        val w = try { WebView(context.applicationContext) } catch (_: Exception) { finish(emptyMap()); return }
        view = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.addJavascriptInterface(Bridge(), "ddImport")
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.url.host == "localhost") WebResourceResponse("text/html", "utf-8", PAGE.byteInputStream()) else null
        }
        w.loadUrl("https://localhost/native-import.html")
        main.postDelayed({ finish(emptyMap()) }, 10_000)
    }

    private fun finish(data: Map<String, String>) {
        val cb = done ?: return
        done = null
        main.removeCallbacksAndMessages(null)
        view?.let { it.removeJavascriptInterface("ddImport"); it.destroy() }
        view = null
        cb(data)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun send(json: String) {
            val data = mutableMapOf<String, String>()
            try {
                val o = JSONObject(json)
                for (k in o.keys()) if (k.startsWith("dd_")) data[k] = o.optString(k)
            } catch (_: Exception) {}
            main.post { finish(data) }
        }
    }

    companion object {
        /** Copies localStorage backups first, then IndexedDB on top (IndexedDB is the real store). */
        private const val PAGE = """<!doctype html><meta charset="utf-8"><script>
(function () {
  var out = {};
  function send() { ddImport.send(JSON.stringify(out)); }
  try {
    Object.keys(localStorage).forEach(function (k) {
      if (k.indexOf('dd_backup_') === 0) out[k.slice(10)] = localStorage.getItem(k);
      else if (k.indexOf('dd_') === 0 && !(k in out)) out[k] = localStorage.getItem(k);
    });
  } catch (e) {}
  if (!window.indexedDB) { send(); return; }
  var req;
  try { req = indexedDB.open('dd_game_db'); } catch (e) { send(); return; }
  // Opening a database that doesn't exist would create an empty one; cancel that.
  req.onupgradeneeded = function () { try { req.transaction.abort(); } catch (e) {} };
  req.onerror = send;
  req.onsuccess = function () {
    var db = req.result;
    if (!db.objectStoreNames.contains('kv')) { db.close(); send(); return; }
    var cur = db.transaction('kv', 'readonly').objectStore('kv').openCursor();
    cur.onerror = send;
    cur.onsuccess = function () {
      var c = cur.result;
      if (c) { out[String(c.key)] = String(c.value); c.continue(); }
      else { db.close(); send(); }
    };
  };
})();
</script>"""
    }
}
