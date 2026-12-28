package com.sasri.downloader

import android.app.Activity
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.engine.Status
import com.sasri.downloader.ui.Web
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Opens the real app and taps real links in its browser.
 * Needs the test website on this computer:  node mac-app/test/server.js  and  adb reverse tcp:8123 tcp:8123
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BrowserTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val home = "http://127.0.0.1:8123/"
    private lateinit var app: ActivityScenario<MainActivity>

    private fun <T> ui(f: () -> T): T { var r: Result<T>? = null; inst.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun until(what: String, ms: Long = 20000, f: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (runCatching(f).getOrDefault(false)) return; SystemClock.sleep(100) }
        shot("timeout"); throw AssertionError("Timed out: $what")
    }
    private fun js(code: String): Any? {
        val done = CountDownLatch(1); var out: String? = null
        ui { Web.tab()!!.view.evaluateJavascript(code) { out = it; done.countDown() } }
        done.await(5, TimeUnit.SECONDS)
        return JSONArray("[$out]").opt(0)
    }
    private fun shot(name: String) { device.takeScreenshot(File(inst.targetContext.getExternalFilesDir(null), "$name.png")) }
    private fun url() = ui { Web.tab()?.view?.url }
    private fun tabs() = ui { Web.tabs.size }
    private fun blocked() = ui { Web.tab()!!.blocked }
    private fun saved(name: String) = Downloads.items.value.firstOrNull { it.fileName == name && it.status == Status.DONE }
    private fun bytes(i: Item) = inst.targetContext.contentResolver.openInputStream(Uri.parse(i.uri))!!.use { it.readBytes().size }

    private fun open() {
        ui { Ui.webFile.value = null; Ui.duplicate.value = null; Ui.tab.value = Tab.Browser }
        until("the browser") { ui { Web.tab() != null } }
        ui { Web.open(Web.tab()!!, home) }
        until("the test page") { url() == home && js("document.readyState==='complete' && !!window.plain && !!window.__sasri") == true }
        SystemClock.sleep(400)
    }
    /** A real touch on the element, so the page sees a trusted tap. */
    private fun tap(id: String) {
        js("document.getElementById('$id').scrollIntoView({block:'center'})"); SystemClock.sleep(300)
        val p = JSONArray(js("(function(){var r=document.getElementById('$id').getBoundingClientRect();return JSON.stringify([(r.x+r.width/2)/innerWidth,(r.y+r.height/2)/innerHeight])})()") as String)
        val at = IntArray(2)
        val (w, h) = ui { val v = Web.tab()!!.view; v.getLocationOnScreen(at); v.width to v.height }
        val x = at[0] + (p.getDouble(0) * w).toFloat(); val y = at[1] + (p.getDouble(1) * h).toFloat()
        val t = SystemClock.uptimeMillis()
        for ((a, d) in listOf(MotionEvent.ACTION_DOWN to 0L, MotionEvent.ACTION_UP to 60L)) {
            val e = MotionEvent.obtain(t, t + d, a, x, y, 0); e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN; inst.uiAutomation.injectInputEvent(e, true); e.recycle()
        }
    }
    private fun download(id: String, name: String, size: Int) {
        open(); tap(id)
        until("the question for $name") { Ui.webFile.value != null }
        val f = Ui.webFile.value!!; assertEquals(name, f.name)
        if (id == "plain") { // press the real button once; the other files go through the same sheet
            val b = device.wait(Until.findObject(By.text("Download")), 15000); SystemClock.sleep(700); shot("save-file")
            assertTrue("the Download button is on screen", b != null); b.click()
            until("the sheet to close") { Ui.webFile.value == null }
        } else ui { f.start(); Ui.webFile.value = null }
        until("$name to be saved") { saved(name) != null }
        assertEquals(size, bytes(saved(name)!!)); assertEquals(1, tabs())
    }

    @Before fun start() {
        Prefs.autoPaste = false
        app = ActivityScenario.launch(MainActivity::class.java); app.moveToState(Lifecycle.State.RESUMED)
        SystemClock.sleep(3500) // intro
    }
    @After fun stop() { app.close() }

    @Test fun a_screens() {
        for (t in Tab.entries) { ui { Ui.tab.value = t }; SystemClock.sleep(2200); shot("screen-${t.name.lowercase()}") }
    }
    @Test fun b_ordinaryLink() = download("plain", "file.zip", 6_000_000)
    @Test fun c_behindSignIn() = download("auth", "report.pdf", 12)
    @Test fun d_newWindow() = download("blank", "other.zip", 3_000_000)
    @Test fun e_madeByThePage() = download("blob", "notes.txt", 10)
    @Test fun f_dataLink() = download("data", "d.csv", 3)
    @Test fun g_buttonOnAnotherSite() = download("cdn", "photos.zip", 10)

    @Test fun h_duplicateAsks() {
        open(); tap("plain"); until("the file") { Ui.webFile.value != null }
        val n = Downloads.items.value.size
        ui { Ui.webFile.value!!.start(); Ui.webFile.value = null }
        until("the duplicate question") { Ui.duplicate.value != null }
        SystemClock.sleep(900); shot("duplicate")
        assertEquals(n, Downloads.items.value.size)
    }
    @Test fun i_popupAd() { open(); tap("ad"); until("the block") { blocked() > 0 }; assertEquals(1, tabs()); assertEquals(home, url()) }
    @Test fun j_linkWithAdBehind() { open(); tap("combo"); until("page2") { url() == home + "page2" }; SystemClock.sleep(500); assertEquals(1, tabs()) }
    @Test fun k_adTakesOverTab() { open(); tap("under"); SystemClock.sleep(2500); assertEquals(1, tabs()); assertEquals(home, url()) }
    @Test fun l_invisibleOverlay() {
        open(); tap("trap"); until("the trap") { js("!!window.overlay") == true }; tap("overlay")
        until("the block") { blocked() > 0 }; assertEquals(1, tabs()); assertEquals(home, url())
    }
    @Test fun m_programFromPopup() { open(); tap("program"); until("the block") { blocked() > 0 }; assertNull(Ui.webFile.value) }
    @Test fun n_realLinkSameTab() { open(); tap("article"); until("the article") { url()!!.endsWith("localhost:8123/article") }; assertEquals(1, tabs()) }
    @Test fun o_library() { ui { Ui.tab.value = Tab.Library }; SystemClock.sleep(1500); shot("library-filled"); ui { Ui.tab.value = Tab.Home }; SystemClock.sleep(1500); shot("home-filled"); assertTrue(Downloads.items.value.isNotEmpty()) }
}
