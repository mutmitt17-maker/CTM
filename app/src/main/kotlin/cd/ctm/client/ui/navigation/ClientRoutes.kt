package cd.ctm.client.ui.navigation

import kotlinx.serialization.Serializable

sealed interface ClientRoute {
    @Serializable data object Login : ClientRoute
    @Serializable data object HomeCredit : ClientRoute
    @Serializable data object MobileMoneyPay : ClientRoute
    @Serializable data object ScheduleHistory : ClientRoute
    @Serializable data object CatalogueSimulator : ClientRoute
    @Serializable data object RemindersHelp : ClientRoute
}
