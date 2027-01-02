package app.sounddownloader

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Knows whether the user is signed in to the sites. Signing in itself happens on the site's own page. */
class Accounts(
    private val scope: CoroutineScope,
    private val freesound: Freesound,
    private val bank: BigSoundBank,
    private val log: DebugLog,
    private val homes: Map<Site, String>,
) {
    private val state = MutableStateFlow(Site.entries.associateWith { if (it.loginPath == null) Account.NotNeeded else Account.Unknown })
    val flow: StateFlow<Map<Site, Account>> = state

    fun refresh() = Site.entries.forEach { site -> scope.launch { check(site) } }

    suspend fun check(site: Site): Account {
        if (site.loginPath == null) return Account.NotNeeded
        state.update { it + (site to Account.Checking) }
        val result = try {
            when (site) {
                Site.FREESOUND -> freesound.account()
                Site.BIGSOUNDBANK -> bank.account()
                Site.OPENGAMEART -> Account.NotNeeded
            }
        } catch (e: SiteException) {
            log.problem(R.string.log_item_failed, site.label, e.problem, e.detail)
            Account.Failed(e.problem)
        }
        log.i(R.string.log_account, site.label, result)
        state.update { it + (site to result) }
        return result
    }

    /** Deletes everything the built-in browser keeps for the site, without looking at it. Main thread only. */
    fun signOut(site: Site) {
        val host = hostOf(homes.getValue(site))
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
            WebStorageCompat.deleteBrowsingDataForSite(WebStorage.getInstance(), host) { recheck(site) }
        } else {
            // Old browser components can only forget everything at once.
            CookieManager.getInstance().removeAllCookies { Site.entries.forEach { recheck(it) } }
        }
        log.i(R.string.log_signed_out, site.label)
    }

    private fun recheck(site: Site) {
        CookieManager.getInstance().flush()
        scope.launch { check(site) }
    }
}
