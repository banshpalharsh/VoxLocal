package com.banshpallabs.voxlocal

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class VoxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Ads.attach(this)
    }
}

/**
 * All ad logic in one place. Rules (AdMob policy + keeping users happy):
 * - Consent form first (EEA/UK/US states); no ads are requested before consent allows it.
 * - App open ad: cold start (not on the very first launch, min 15 min apart) or coming back
 *   to the app after 4+ hours. Never right after another full-screen ad.
 * - Interstitial: after every 2nd generated voice note, at least 60 s after any full-screen ad.
 * - Rewarded: only when the user chooses to watch one (big voice-pack downloads).
 * - Banner: Library tab only.
 * Ads never block the app: if an ad isn't ready, the action just goes ahead.
 */
object Ads : Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {
    private const val COLD_START_GAP_MS = 15 * 60_000L
    private const val RESUME_GAP_MS = 4 * 60 * 60_000L
    private const val FULLSCREEN_GAP_MS = 60_000L
    private const val NOTES_PER_INTERSTITIAL = 2
    private const val COLD_START_WINDOW_MS = 4_000L
    private const val AD_EXPIRY_MS = 4 * 60 * 60_000L

    private lateinit var app: Application
    private val prefs by lazy { app.getSharedPreferences("ads", Context.MODE_PRIVATE) }
    private val started = AtomicBoolean(false)
    private var activity: Activity? = null
    private var firstLaunchEver = false
    private var sawFirstStart = false
    private var coldStartAt = 0L

    /** Compose-visible: ads may be requested (consent done). */
    var ready by mutableStateOf(false)
        private set
    /** Compose-visible: show a "Privacy & ad settings" entry (required in some regions). */
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    private var showing = false
    private var lastFullScreenAt = 0L
    private var notesSinceAd = 0

    private var appOpen: AppOpenAd? = null
    private var appOpenLoadedAt = 0L
    private var loadingAppOpen = false
    private var interstitial: InterstitialAd? = null
    private var loadingInterstitial = false
    private var rewarded: RewardedAd? = null
    private var loadingRewarded = false

    fun attach(application: Application) {
        app = application
        firstLaunchEver = !prefs.getBoolean("launched", false)
        prefs.edit().putBoolean("launched", true).apply()
        application.registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    // ------------------------------------------------------------ consent + init

    /** Call from MainActivity.onCreate. Shows the consent form if the user's region needs it. */
    fun gatherConsent(act: Activity) {
        coldStartAt = SystemClock.elapsedRealtime()
        val info = UserMessagingPlatform.getConsentInformation(act)
        info.requestConsentInfoUpdate(
            act,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(act) { _ ->
                    privacyOptionsRequired = info.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    if (info.canRequestAds()) startSdk()
                }
            },
            { _ -> if (info.canRequestAds()) startSdk() },
        )
        // Consent given in an earlier session: start right away.
        if (info.canRequestAds()) startSdk()
    }

    fun showPrivacyOptions(act: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(act) { _ -> }
    }

    private fun startSdk() {
        if (!started.compareAndSet(false, true)) return
        thread(name = "ads-init") {
            MobileAds.initialize(app) { _ ->
                Handler(Looper.getMainLooper()).post {
                    ready = true
                    loadAppOpen()
                    loadInterstitial()
                    loadRewarded()
                }
            }
        }
    }

    private fun now() = System.currentTimeMillis()
    private fun request() = AdRequest.Builder().build()

    private fun finishedFullScreen() {
        showing = false
        lastFullScreenAt = now()
    }

    // ------------------------------------------------------------ app open

    private fun loadAppOpen() {
        if (!ready || loadingAppOpen) return
        if (appOpen != null && now() - appOpenLoadedAt < AD_EXPIRY_MS) return
        loadingAppOpen = true
        AppOpenAd.load(app, BuildConfig.AD_APP_OPEN, request(), object : AppOpenAd.AppOpenAdLoadCallback() {
            override fun onAdLoaded(ad: AppOpenAd) {
                loadingAppOpen = false
                appOpen = ad
                appOpenLoadedAt = now()
                // Cold start: show it if it arrived while the app is still opening.
                if (SystemClock.elapsedRealtime() - coldStartAt < COLD_START_WINDOW_MS) showAppOpen(COLD_START_GAP_MS)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingAppOpen = false
            }
        })
    }

    private fun showAppOpen(minGap: Long) {
        if (firstLaunchEver || showing) return
        val act = activity ?: return
        if (now() - prefs.getLong("lastAppOpen", 0) < minGap) return
        if (now() - lastFullScreenAt < FULLSCREEN_GAP_MS) return
        val ad = appOpen
        if (ad == null || now() - appOpenLoadedAt >= AD_EXPIRY_MS) {
            appOpen = null
            loadAppOpen()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                prefs.edit().putLong("lastAppOpen", now()).apply()
            }

            override fun onAdDismissedFullScreenContent() {
                finishedFullScreen()
                loadAppOpen()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                showing = false
                loadAppOpen()
            }
        }
        appOpen = null
        showing = true
        ad.show(act)
    }

    /** App came back to the foreground (not the first start of this process). */
    override fun onStart(owner: LifecycleOwner) {
        if (!sawFirstStart) {
            sawFirstStart = true
            return
        }
        if (ready) showAppOpen(RESUME_GAP_MS)
    }

    // ------------------------------------------------------------ interstitial

    private fun loadInterstitial() {
        if (!ready || loadingInterstitial || interstitial != null) return
        loadingInterstitial = true
        InterstitialAd.load(app, BuildConfig.AD_INTERSTITIAL, request(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) {
                loadingInterstitial = false
                interstitial = ad
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingInterstitial = false
            }
        })
    }

    /** Call when a voice note is ready. [then] always runs (after the ad closes, or right away). */
    fun afterVoiceNote(then: () -> Unit) {
        notesSinceAd++
        val act = activity
        val ad = interstitial
        val due = notesSinceAd >= NOTES_PER_INTERSTITIAL && now() - lastFullScreenAt >= FULLSCREEN_GAP_MS
        if (!ready || act == null || ad == null || showing || !due) {
            loadInterstitial()
            then()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                notesSinceAd = 0
            }

            override fun onAdDismissedFullScreenContent() {
                finishedFullScreen()
                loadInterstitial()
                then()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                showing = false
                loadInterstitial()
                then()
            }
        }
        interstitial = null
        showing = true
        ad.show(act)
    }

    // ------------------------------------------------------------ rewarded

    private fun loadRewarded() {
        if (!ready || loadingRewarded || rewarded != null) return
        loadingRewarded = true
        RewardedAd.load(app, BuildConfig.AD_REWARDED, request(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                loadingRewarded = false
                rewarded = ad
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingRewarded = false
            }
        })
    }

    /**
     * User chose to watch a video. [onReward] runs if they watched it, or straight away when no
     * ad is available (offline, no fill) so the feature is never locked. Closing early = nothing.
     */
    fun watchRewarded(onReward: () -> Unit) {
        val act = activity
        val ad = rewarded
        if (!ready || act == null || ad == null || showing) {
            loadRewarded()
            onReward()
            return
        }
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                finishedFullScreen()
                loadRewarded()
                if (earned) onReward()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                showing = false
                loadRewarded()
                onReward()
            }
        }
        rewarded = null
        showing = true
        ad.show(act) { _ -> earned = true }
    }

    // ------------------------------------------------------------ activity tracking

    override fun onActivityStarted(a: Activity) {
        if (a is MainActivity) activity = a
    }

    override fun onActivityDestroyed(a: Activity) {
        if (activity === a) activity = null
    }

    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityResumed(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
}

/** Adaptive anchored banner. Renders nothing until consent allows ads. */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    if (!Ads.ready) return
    val widthDp = LocalConfiguration.current.screenWidthDp
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx ->
            AdView(ctx).apply {
                adUnitId = BuildConfig.AD_BANNER
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, widthDp))
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = { it.destroy() },
    )
}
