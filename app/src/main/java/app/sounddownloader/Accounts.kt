package app.sounddownloader

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Knows whether the user is signed in to the two sites. Signing in itself happens on the site's own page. */
class Accounts(
    private val scope: CoroutineScope,
    private val freesound: Freesound,
    private val bank: BigSoundBank,
    private val log: DebugLog,
    private val homes: Map<Site, String>,
) {
    private val state = MutableStateFlow(Site.entries.associateWith<Site, Account> { Account.Unknown })
    val flow: StateFlow<Map<Site, Account>> = state

    fun refresh() = Site.entries.forEach { site -> scope.launch { check(site) } }

    suspend fun check(site: Site): Account {
        state.update { it + (site to Account.Checking) }
        val result = try {
            when (site) {
                Site.FREESOUND -> freesound.account()
                Site.BIGSOUNDBANK -> bank.account()
            }
        } catch (e: SiteException) {
            log.i(R.string.log_item_failed, site.label, e.problem, e.detail)
            Account.Failed(e.problem)
        }
        log.i(R.string.log_account, site.label, result)
        state.update { it + (site to result) }
        return result
    }

    fun signOut(site: Site) {
        val cookies = CookieManager.getInstance()
        val home = homes.getValue(site)
        val host = site.home.removePrefix("https://")
        cookies.getCookie(home).orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { name ->
            cookies.setCookie(home, "$name=; Max-Age=0; Path=/")
            cookies.setCookie(home, "$name=; Max-Age=0; Path=/; Secure; Domain=.$host")
        }
        cookies.flush()
        WebStorage.getInstance().deleteOrigin(home)
        log.i(R.string.log_signed_out, site.label)
        state.update { it + (site to Account.SignedOut) }
    }
}
