package com.ctm.credit.client

import com.ctm.credit.client.catalogue.CatalogueSimulatorViewModel
import com.ctm.credit.client.contract.ContractViewModel
import com.ctm.credit.client.login.ClientLoginViewModel
import com.ctm.credit.client.pay.PayInstructionsViewModel
import com.ctm.credit.client.support.SupportViewModel
import com.ctm.credit.model.Frequency
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ClientViewModelTest {

    @Test
    fun `login normalizes 08 and 09 DRC numbers and persists encrypted tokens`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi()
        val tokens = FakeClientTokenStore()
        val vm = ClientLoginViewModel(api, tokens, scope)

        vm.requestCode("081 234 5678")
        advanceUntilIdle()

        assertEquals("+243812345678", api.lastRequestedPhone)
        val codeStep = assertIs<ClientLoginViewModel.State.EnterCode>(vm.state.value)
        assertEquals("+243812345678", codeStep.phone)

        vm.verifyCode(codeStep.phone, "123456")
        advanceUntilIdle()

        assertIs<ClientLoginViewModel.State.LoggedIn>(vm.state.value)
        assertEquals("acc-1", tokens.access)
        assertEquals("ref-1", tokens.refresh)
    }

    @Test
    fun `login rejects non-client role and invalid phone or otp`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi().apply {
            meResult = ClientResult.Ok(
                ClientAccountSession("u1", "field_agent", "active", null, "ag1", null),
            )
        }
        val tokens = FakeClientTokenStore()
        val vm = ClientLoginViewModel(api, tokens, scope)

        vm.requestCode("0712345678")
        assertIs<ClientLoginViewModel.State.Error>(vm.state.value)

        vm.requestCode("0991234567")
        advanceUntilIdle()
        assertIs<ClientLoginViewModel.State.EnterCode>(vm.state.value)

        vm.verifyCode("+243991234567", "12a4")
        val badOtp = assertIs<ClientLoginViewModel.State.Error>(vm.state.value)
        assertEquals("+243991234567", badOtp.phone)

        vm.verifyCode("+243991234567", "654321")
        advanceUntilIdle()
        val roleErr = assertIs<ClientLoginViewModel.State.Error>(vm.state.value)
        assertTrue(roleErr.message.contains("field_agent"))
        assertEquals(null, tokens.access)
    }

    @Test
    fun `contract vm opens active contract detail with schedule, payments and progress`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi().apply {
            val c1 = FakeClientApi.sampleContract("c-1")
            contractsResult = ClientResult.Ok(listOf(c1))
            statusById["c-1"] = ClientResult.Ok(FakeClientApi.sampleStatus(deviceState = "locked", penalty = "2.50", total = "95.84"))
            scheduleById["c-1"] = ClientResult.Ok(
                listOf(
                    FakeClientApi.sampleInstallment(1, LocalDate.of(2026, 4, 1), "46.67", "46.67", InstallmentStatus.PAID),
                    FakeClientApi.sampleInstallment(2, LocalDate.of(2026, 5, 1), "46.67", "0.00", InstallmentStatus.OVERDUE),
                    FakeClientApi.sampleInstallment(3, LocalDate.of(2026, 6, 1), "46.66", "0.00", InstallmentStatus.PENDING),
                ),
            )
            paymentsById["c-1"] = ClientResult.Ok(listOf(FakeClientApi.samplePayment()))
        }
        val vm = ContractViewModel(api, scope)

        vm.load()
        advanceUntilIdle()

        val state = assertIs<ContractViewModel.State.Detail>(vm.state.value)
        assertTrue(state.detail.isLocked)
        assertEquals(2, state.detail.nextInstallment?.number)
        assertEquals(1, state.detail.paidInstallmentsCount)
        assertEquals(1, state.detail.overdueInstallmentsCount)
        assertEquals(BigDecimal("46.67"), state.detail.totalPaidOnSchedule)
    }

    @Test
    fun `pay instructions calculates due plus penalty and detects payment + unlock`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi().apply {
            merchantsResult = ClientResult.Ok(
                listOf(
                    MerchantAccount("mpesa", "12345", "CTM M-Pesa", true),
                    MerchantAccount("airtel_money", "67890", "CTM Airtel", true),
                    MerchantAccount("orange_money", "99999", "Inactif", false),
                ),
            )
            statusById["c-1"] = ClientResult.Ok(FakeClientApi.sampleStatus("unlocked", "0.00", "46.66"))
            paymentsById["c-1"] = ClientResult.Ok(
                listOf(
                    FakeClientApi.samplePayment("pay-1", "46.67"),
                    FakeClientApi.samplePayment("pay-2", "49.17"),
                ),
            )
        }
        val detail = com.ctm.credit.client.contract.ContractDetail(
            profile = null,
            contract = FakeClientApi.sampleContract("c-1"),
            allContracts = listOf(FakeClientApi.sampleContract("c-1")),
            status = FakeClientApi.sampleStatus("locked", "2.50", "95.84"),
            schedule = listOf(
                FakeClientApi.sampleInstallment(1, LocalDate.of(2026, 4, 1), "46.67", "46.67", InstallmentStatus.PAID),
                FakeClientApi.sampleInstallment(2, LocalDate.of(2026, 5, 1), "46.67", "0.00", InstallmentStatus.OVERDUE),
                FakeClientApi.sampleInstallment(3, LocalDate.of(2026, 6, 1), "46.66", "0.00", InstallmentStatus.PENDING),
            ),
            payments = listOf(FakeClientApi.samplePayment()),
            penalties = emptyList(),
            closureDocuments = emptyList(),
        )
        val vm = PayInstructionsViewModel(api, scope) { LocalDate.of(2026, 5, 5) }

        vm.prepare(detail)
        advanceUntilIdle()

        val ready = assertIs<PayInstructionsViewModel.State.Ready>(vm.state.value)
        assertEquals(2, ready.merchants.size)
        assertEquals("CT-2026-000042", ready.reference)
        assertEquals(BigDecimal("46.67"), ready.dueNow)
        assertEquals(BigDecimal("2.50"), ready.penalty)
        assertEquals(BigDecimal("49.17"), ready.suggestedAmount)

        var refreshed = false
        vm.checkNow { refreshed = true }
        advanceUntilIdle()

        val afterCheck = assertIs<PayInstructionsViewModel.State.Ready>(vm.state.value)
        assertTrue(refreshed)
        assertTrue(afterCheck.confirmedPaymentDetected)
        assertTrue(afterCheck.deviceUnlockedDetected)
    }

    @Test
    fun `catalogue simulator computes server-aligned LoanCalculator offer even when catalogue is RLS restricted`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi()
        val vm = CatalogueSimulatorViewModel(api, scope) { LocalDate.of(2026, 1, 1) }

        vm.load()
        advanceUntilIdle()

        val ready = assertIs<CatalogueSimulatorViewModel.State.Ready>(vm.state.value)
        assertTrue(ready.items.isEmpty())
        assertTrue(ready.catalogueRestrictedReason != null)

        // Trop faible acompte (< 20%)
        vm.simulate(null, "100", "10", 90, Frequency.WEEKLY)
        val afterInvalid = assertIs<CatalogueSimulatorViewModel.State.Ready>(vm.state.value)
        assertIs<CatalogueSimulatorViewModel.SimulationOutcome.Invalid>(afterInvalid.simulation)

        // Offre valide identique au vecteur serveur (100 USD, 30 acompte, 90 jours, hebdomadaire)
        vm.simulate(null, "100", "30", 90, Frequency.WEEKLY)
        val afterValid = assertIs<CatalogueSimulatorViewModel.State.Ready>(vm.state.value)
        val valid = assertIs<CatalogueSimulatorViewModel.SimulationOutcome.Valid>(afterValid.simulation)
        assertEquals(BigDecimal("86.14"), valid.offer.totalDue)
        assertEquals(BigDecimal("6.63"), valid.offer.installmentAmount)
        assertEquals(13, valid.offer.installmentCount)
    }

    @Test
    fun `support vm loads real agencies`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val api = FakeClientApi()
        val vm = SupportViewModel(api, scope)

        vm.load()
        advanceUntilIdle()

        val ready = assertIs<SupportViewModel.State.Ready>(vm.state.value)
        assertEquals(1, ready.agencies.size)
        assertEquals("Agence Gombe", ready.agencies.first().name)
    }
}
