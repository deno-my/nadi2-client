package com.nadi2.client.ui.affiliate

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.affiliate_cash_out
import com.nadi2.client.ui.resources.affiliate_convert
import com.nadi2.client.ui.resources.affiliate_earnings
import com.nadi2.client.ui.resources.affiliate_payouts
import com.nadi2.client.ui.resources.affiliate_referrals
import com.nadi2.client.ui.resources.affiliate_title
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal val AffiliateList.title: StringResource
    get() = when (this) {
        AffiliateList.REFERRALS -> Res.string.affiliate_referrals
        AffiliateList.EARNINGS -> Res.string.affiliate_earnings
        AffiliateList.PAYOUTS -> Res.string.affiliate_payouts
    }

internal val PayoutKind.title: StringResource get() = if (this == PayoutKind.CREDIT) Res.string.affiliate_convert else Res.string.affiliate_cash_out

/**
 * Settings, Affiliate. The lists are pages over it. Using the money is a page on a phone and a dialog
 * on a computer.
 */
class AffiliateArea(private val model: AffiliateViewModel) : SettingsArea {
    override fun open() {
        model.check()
        model.load()
    }

    override fun leave() = model.leave()

    override fun back(): Boolean = model.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by model.state.collectAsStateWithLifecycle()
        val desktop = Nadi2Theme.isDesktop
        val terms = state.overview?.takeIf { desktop && it.open }?.terms?.line()
        return listOfNotNull(
            SettingsAreaPage(AffiliateArea::class, stringResource(Res.string.affiliate_title), subtitle = terms, wide = true) { AffiliatePageContent(model, state) },
            when (val place = state.place) {
                null -> null
                is AffiliatePlace.Of -> SettingsAreaPage(place, stringResource(place.list.title), wide = true) { AffiliateListPage(model, place.list) }
                is AffiliatePlace.Payout -> if (desktop) null else SettingsAreaPage(place, stringResource(place.kind.title), fills = true) {
                    PayoutPage(model, remember(place) { model.form(place.kind) }, state)
                }
            },
        )
    }

    @Composable
    override fun Questions() {
        val state by model.state.collectAsStateWithLifecycle()
        val place = state.place
        if (Nadi2Theme.isDesktop && place is AffiliatePlace.Payout) Nadi2Dialog({ model.back() }) { PayoutDialog(model, remember(place) { model.form(place.kind) }, state) }
        if (state.customizing) Nadi2Dialog(model::closeCustomize) { CustomizeCode(model, state) }
    }
}
