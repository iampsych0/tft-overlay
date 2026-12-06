package com.tftoverlay.app;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;

/** Blocks ads and site chat widgets inside the overlay's WebView. Always on. */
final class AdBlock {

    private AdBlock() {}

    /** Ad and ad-tracking hosts; a request to one of them or a subdomain is blocked. */
    private static final String[] HOSTS = {
            // Google ads
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "googletagservices.com", "pagead2.googlesyndication.com",
            "fundingchoicesmessages.google.com",
            // Korean ad networks
            "mobon.net", "dable.io", "realclick.co.kr", "adop.cc", "cauly.co.kr",
            "display.ad.daum.net", "adfit.kakao.com", "kas.daumcdn.net", "tenping.kr",
            "mediacategory.com", "nasmedia.co.kr", "adpopcorn.com", "targetpush.co.kr",
            "criteo.com", "criteo.net", "ad.naver.com", "adcr.naver.com",
            // Header bidding / exchanges / video ads
            "amazon-adsystem.com", "adnxs.com", "pubmatic.com", "rubiconproject.com",
            "openx.net", "casalemedia.com", "adsrvr.org", "smartadserver.com",
            "taboola.com", "outbrain.com", "teads.tv", "triplelift.com", "sharethrough.com",
            "33across.com", "gumgum.com", "media.net", "yieldmo.com", "indexww.com",
            "playwire.com", "nitropay.com", "ezoic.net", "ezojs.com", "venatus.com",
            "venatusmedia.com", "adinplay.com", "snigel.com", "publift.com", "fuseplatform.net",
            "aniview.com", "vidazoo.com", "primis.tech", "connatix.com", "springserve.com",
            "adsafeprotected.com", "moatads.com", "doubleverify.com",
            // Video ads (players that float over the page)
            "imasdk.googleapis.com", "spotxchange.com", "spotx.tv", "fwmrm.net", "freewheel.tv",
            "tremorhub.com", "lkqd.net", "innovid.com", "unrulymedia.com", "smartclip.net",
            "adform.net", "admixer.net", "adkernel.com", "vlitag.com", "adpushup.com",
            "jwpltx.com", "videoo.tv", "exco.com", "ex.co", "minutemedia-prebid.com",
            "mezzomedia.co.kr", "tg360tech.com", "adnmore.co.kr", "cizion.com", "adbinead.com",
            // OP.GG's own ad loader (js.opgg.beer, css.opgg.beer)
            "opgg.beer",
            // Site chat widgets (the floating chat button)
            "channel.io", "widget.intercom.io", "js.intercomcdn.com", "intercom.io",
            "client.crisp.chat", "embed.tawk.to", "static.zdassets.com", "zopim.com",
            "happytalk.io", "beusable.net",
    };

    /** Hides ad slots that were left empty after their content was blocked. */
    static final String HIDE_CSS =
            "ins.adsbygoogle,[id^='google_ads'],[id^='div-gpt-ad'],[id*='gpt-ad'],"
            + "iframe[src*='doubleclick'],iframe[src*='googlesyndication'],"
            + "iframe[id^='google_ads'],[data-google-query-id],[class*='adsbygoogle'],"
            + "[id^='nitropay'],[class*='nitropay'],[id*='-ad-slot'],"
            // chat buttons, in case the widget comes from the site's own server
            + "#ch-plugin,[id^='ch-plugin'],#channel-talk,[class*='ChannelTalk'],"
            + "#intercom-container,.intercom-lightweight-app,.intercom-launcher,"
            + "#crisp-chatbox,.crisp-client,#launcher[title*='chat' i],"
            // BROS.GG promotion banner above the menu
            + "[class*='topBanner']"
            + "{display:none!important}";

    /**
     * Hides small floating buttons stuck to the lower left/right of the page, such as a
     * site's own chat or inquiry button that no host list can catch. Re-checks when the
     * page changes, at most once a second.
     */
    private static final String FLOATING_JS = "(function(){if(window.__tftovF)return;window.__tftovF=1;"
            + "function scan(){var W=innerWidth,H=innerHeight,els=document.querySelectorAll('body *');"
            + "for(var i=0;i<els.length;i++){var e=els[i];if(getComputedStyle(e).position!=='fixed')continue;"
            + "var r=e.getBoundingClientRect();"
            + "if(r.width<16||r.height<16)continue;"
            // a box floating in the lower part of the screen that holds a video or iframe: an ad player
            + "var media=e.tagName==='IFRAME'||e.tagName==='VIDEO'||e.querySelector('iframe,video');"
            + "if(media&&r.bottom>H*0.5&&r.height<=H*0.7&&r.width<=W*0.95){"
            + "e.style.setProperty('display','none','important');continue;}"
            // a small button in the lower left/right corner: chat or inquiry button
            + "if(r.width>170||r.height>170)continue;"
            + "if(r.top<H*0.35)continue;if(r.left>160&&W-r.right>160)continue;"
            + "e.style.setProperty('display','none','important');}"
            // promotion popups (BROS.GG's 치지직 dialog): close them so the page stays tappable
            + "var d=document.querySelectorAll('dialog[open][aria-labelledby*=\\'promotion\\']');"
            + "for(var k=0;k<d.length;k++){try{d[k].close();}catch(x){}d[k].style.setProperty('display','none','important');}}"
            + "var t=0;function later(){if(t)return;t=setTimeout(function(){t=0;scan();},1000);}"
            + "scan();setTimeout(scan,1500);setTimeout(scan,4000);"
            + "new MutationObserver(later).observe(document.documentElement,{childList:true,subtree:true});})();";

    static final String HIDE_JS = "(function(){if(document.getElementById('tftov-ab'))return;"
            + "var s=document.createElement('style');s.id='tftov-ab';s.textContent=\""
            + HIDE_CSS + "\";(document.head||document.documentElement).appendChild(s);})();"
            + FLOATING_JS;

    static boolean isAd(Uri url) {
        String host = url.getHost();
        if (host == null) return false;
        host = host.toLowerCase();
        for (String h : HOSTS) {
            if (host.equals(h) || host.endsWith("." + h)) return true;
        }
        return false;
    }

    static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }
}
