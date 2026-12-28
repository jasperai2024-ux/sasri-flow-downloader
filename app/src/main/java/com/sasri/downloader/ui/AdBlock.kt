package com.sasri.downloader.ui

/** Ad, tracker and pop-under blocking for the SaSri browser. */
object AdBlock {
    private val HOSTS: Set<String> = """
        doubleclick.net googlesyndication.com googleadservices.com adservice.google.com adservice.google.co.in google-analytics.com
        googletagservices.com googletagmanager.com pagead2.googlesyndication.com imasdk.googleapis.com fundingchoicesmessages.google.com
        adnxs.com adsrvr.org taboola.com outbrain.com criteo.com criteo.net pubmatic.com rubiconproject.com openx.net casalemedia.com
        amazon-adsystem.com media.net advertising.com yieldmo.com moatads.com scorecardresearch.com quantserve.com zedo.com
        smartadserver.com adform.net bidswitch.net sharethrough.com teads.tv 3lift.com triplelift.com indexww.com contextweb.com
        spotxchange.com spotx.tv springserve.com lijit.com sovrn.com gumgum.com undertone.com conversantmedia.com mathtag.com
        adroll.com revcontent.com mgid.com adblade.com content.ad zergnet.com nativeads.com propellerads.com propellerclick.com
        popads.net popcash.net popmyads.com poponclick.com popunder.net onclickads.net onclkds.com onclickalgo.com onclickperformance.com
        adsterra.com adsterratools.com adcash.com exoclick.com exosrv.com exdynsrv.com juicyads.com trafficjunky.net trafficjunky.com
        trafficstars.com tsyndicate.com trafficfactory.biz plugrush.com hilltopads.net hilltopads.com a-ads.com clickadu.com clickaine.com
        admaven.com ad-maven.com monetag.com galaksion.com evadav.com richpush.co pushground.com rollerads.com adspyglass.com
        clickadilla.com dolohen.com bebi.com adxpremium.com adsco.re aclib.net acint.net 2mdn.net serving-sys.com flashtalking.com
        innovid.com doubleverify.com adsafeprotected.com iasds01.com tapad.com bluekai.com krxd.net exelator.com rlcdn.com
        demdex.net everesttech.net omtrdc.net adsymptotic.com adtechus.com yieldlab.net smaato.net inmobi.com applovin.com
        unityads.unity3d.com vungle.com chartboost.com startappservice.com ironsrc.com supersonicads.com mopub.com adcolony.com
        appnext.com mobvista.com mintegral.com adtiming.com bytedance-ads.com pangle.io ads.yahoo.com adtech.yahoo.com
        bounceexchange.com propeller-tracking.com go.oclasrv.com oclasrv.com adskeeper.com adskeeper.co.uk mgid.co.uk
        lockerdome.com zeusadx.com vidoomy.com primis.tech connatix.com aniview.com vdo.ai ezoic.net ezojs.com adthrive.com
        mediavine.com adsbygoogle.com securepubads.g.doubleclick.net stats.g.doubleclick.net ad.doubleclick.net
        hotjar.com mouseflow.com crazyegg.com clarity.ms luckyorange.com fullstory.com inspectlet.com
        coinhive.com coin-hive.com jsecoin.com cryptoloot.pro minero.cc webminepool.com
        adf.ly linkbucks.com shorte.st sh.st ouo.io exe.io bc.vc adfoc.us shrinkme.io
        betterads.co bidvertiser.com infolinks.com chitika.com kontera.com vibrantmedia.com intellitxt.com
        pornhub-ads.com trafficshop.com ero-advertising.com adxxx.com
        notix.io pushnami.com izooto.com onesignal.com pushengage.com subscribers.com sendpulse.com
        ad-delivery.net adtelligent.com adkernel.com bidtellect.com districtm.io emxdgt.com getpublica.com
        adpushup.com vidazoo.com ssp.yahoo.com rtbhouse.com rtb.adx1.com adx1.com rtbsystem.com
        trk.rtbserve.io rtbserve.io realsrv.com syndication.realsrv.com magsrv.com wpnrtnmrewunrtok.xyz
        whos.amung.us statcounter.com histats.com
    """.trim().split(Regex("\\s+")).toSet()

    private val URL_PATTERNS = listOf(
        "/adsbygoogle", "/pagead/", "/ads.js", "/ad.js", "/popunder", "/pop.js", "/popup.js", "/popads", "/clickunder",
        "/prebid", "prebid.js", "/advert", "/adserver", "/adframe", "/banners/ad", "/afs/ads", "googleads", "/adtag",
        "/doubleclick", "/ads?", "/ads/", "-ads.js", "/ad_", "/adview", "/advertising/", "/sponsor", "/vast.xml", "/vpaid",
    )

    fun isAdHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        var h = host.lowercase()
        while (true) {
            if (h in HOSTS) return true
            val i = h.indexOf('.')
            if (i < 0 || h.indexOf('.', i + 1) < 0) return false
            h = h.substring(i + 1)
        }
    }

    fun isAdUrl(url: String, host: String?): Boolean {
        if (isAdHost(host)) return true
        val u = url.lowercase()
        return URL_PATTERNS.any { u.contains(it) }
    }

    /** example.co.in and www.example.co.in count as the same site. */
    fun site(host: String?): String {
        val parts = (host ?: "").lowercase().split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return parts.joinToString(".")
        val two = parts.takeLast(2).joinToString(".")
        val secondLevel = setOf("co.in", "co.uk", "com.au", "co.jp", "com.br", "net.in", "org.in", "gov.in", "ac.in", "co.za", "com.sg", "com.my")
        return if (two in secondLevel) parts.takeLast(3).joinToString(".") else two
    }

    /** Hides common ad boxes once the page has loaded. */
    const val CSS = "ins.adsbygoogle,[id^='google_ads'],[id^='div-gpt-ad'],[id*='taboola'],[class*='taboola'],[id*='outbrain'],[class*='outbrain']," +
        "iframe[src*='doubleclick'],iframe[src*='googlesyndication'],iframe[src*='adsterra'],iframe[src*='exoclick'],.adsbox,.ad-banner,.ad-container," +
        ".adBanner,.advert,.advertisement,[class^='ad-slot'],[class*=' ad-slot'],[data-ad-slot],[data-ad-client],.sponsored-ad,#ad-banner{display:none!important}"

    val SCRIPT = """
        (function(){
          if (window.__sasri) return; window.__sasri = 1;
          var css = "$CSS";
          function addCss(){ try { var s=document.createElement('style'); s.textContent=css; (document.head||document.documentElement).appendChild(s);} catch(e){} }
          if (document.readyState==='loading') document.addEventListener('DOMContentLoaded', addCss); else addCss();
          // Remember what the person really tapped, so the app can tell a link from a pop-up ad.
          function real(a){ var r=a.getBoundingClientRect(), s=getComputedStyle(a);
            if (r.width*r.height > innerWidth*innerHeight*0.5 || s.visibility==='hidden' || Number(s.opacity)<0.1) return false;
            return !!(a.innerText.trim() || a.querySelector('img,svg,picture,video,canvas') || a.getAttribute('aria-label') || s.backgroundImage!=='none'); }
          document.addEventListener('click', function(e){ if (!e.isTrusted) return;
            var a = e.target && e.target.closest && e.target.closest('a[href]');
            window.__sasriClick = { h: a && real(a) ? String(a.href) : '', t: Date.now() }; }, true);
        })();
    """.trimIndent()
}
