package com.ctm.credit.http.client

import com.ctm.credit.client.CatalogueFetchResult
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.InstallmentStatus
import com.ctm.credit.security.DeviceFingerprint
import com.ctm.credit.security.TokenStore
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HttpClientApiTest {
    private lateinit var server: MockWebServer
    private lateinit var tokens: InMemoryTokens
    private lateinit var api: HttpClientApi

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokens = InMemoryTokens("initial-access", "initial-refresh")
        val config = ClientHttpConfig(server.url("/").toString(), "anon-key-test")
        val http = ClientSupabaseHttp(config, tokens, FakeFingerprint)
        api = HttpClientApi(http)
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `send_otp and verify_otp hit client-auth with expected payload`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"tok-a","refresh_token":"tok-r","user":{"id":"u1"}}""",
            ),
        )

        val otpRes = api.requestOtp("+243812345678")
        assertIs<ClientResult.Ok<Unit>>(otpRes)
        val req1 = server.takeRequest()
        assertEquals("/functions/v1/client-auth", req1.path)
        assertEquals("anon-key-test", req1.getHeader("apikey"))
        assertEquals("fp-test-1234", req1.getHeader("x-device-fingerprint"))
        assertTrue(req1.body.readUtf8().contains(""""action":"send_otp""""))

        val verifyRes = api.verifyOtp("+243812345678", "654321")
        val verified = assertIs<ClientResult.Ok<com.ctm.credit.client.ClientTokens>>(verifyRes)
        assertEquals("tok-a", verified.value.accessToken)
        assertEquals("tok-r", verified.value.refreshToken)
        val req2 = server.takeRequest()
        assertTrue(req2.body.readUtf8().contains(""""code":"654321""""))
    }

    @Test
    fun `401 triggers refresh_token and replays contract_status with BigDecimal precision`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"jwt expired"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"fresh-access","refresh_token":"fresh-refresh"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "currency": "USD",
                    "contract_status": "active",
                    "device_state": "locked",
                    "status_color": "#C0392B",
                    "lock_reason": "overdue >= 3 days",
                    "lock_provider": "android_enterprise",
                    "overdue_days": 5,
                    "penalty_outstanding_usd": "3.45",
                    "total_outstanding_usd": 99.99,
                    "open_task": null
                  }
                }
                """.trimIndent(),
            ),
        )

        val res = api.contractStatus("contract-uuid-1")
        val ok = assertIs<ClientResult.Ok<com.ctm.credit.client.ContractStatus>>(res)
        assertEquals("locked", ok.value.deviceState)
        assertEquals(5, ok.value.overdueDays)
        assertEquals(BigDecimal("3.45"), ok.value.penaltyOutstanding)
        assertEquals(BigDecimal("99.99"), ok.value.totalOutstanding)
        assertEquals("fresh-access", tokens.access)
        assertEquals("fresh-refresh", tokens.refresh)

        val r1 = server.takeRequest()
        val r2 = server.takeRequest()
        val r3 = server.takeRequest()
        assertEquals("/functions/v1/api", r1.path)
        assertEquals("/auth/v1/token?grant_type=refresh_token", r2.path)
        assertEquals("Bearer fresh-access", r3.getHeader("Authorization"))
    }

    @Test
    fun `reads contracts, schedule, payments, policy, merchants and agencies accurately`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [{
                  "id":"c1",
                  "loan_application_id":"a1",
                  "version":1,
                  "contract_number":"CT-2026-000123",
                  "start_date":"2026-01-01",
                  "end_date":"2026-04-01",
                  "interest_rate":"0.0600",
                  "total_payable":"130.55",
                  "status":"active",
                  "terms_snapshot":{"device":"Tecno Spark 20","imei":"490154203237518","grace_days":2,"lock_after_days_overdue":3,"remote_lock_accepted":true}
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [{
                  "id":"rs1",
                  "installment_number":1,
                  "due_date":"2026-02-01",
                  "amount_due":"43.52",
                  "amount_paid":"20.00",
                  "interest_fee_due":"3.52",
                  "principal_due":"40.00",
                  "interest_fee_paid":"3.52",
                  "principal_paid":"16.48",
                  "status":"partial"
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [{
                  "id":"p1",
                  "external_transaction_id":"OM-7712",
                  "amount":"20.00",
                  "payment_method":"orange_money",
                  "status":"success",
                  "created_at":"2026-01-20T12:00:00Z"
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [{
                  "down_payment_min_pct":20,
                  "down_payment_max_pct":50,
                  "allowed_durations":[30,60,90],
                  "processing_fee_rate":0.03,
                  "interest_rate_per_30_days":0.06,
                  "penalty_rate_per_day":0.01,
                  "grace_days":2,
                  "lock_after_days_overdue":3,
                  "penalty_cap_rate":1.0
                }]
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"provider":"mpesa","merchant_number":"112233","display_name":"CTM M-Pesa","active":true}]""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"id":"ag1","name":"Agence Matadi","region":"Kongo Central"}]""",
            ),
        )

        val contracts = assertIs<ClientResult.Ok<List<com.ctm.credit.client.ContractSummary>>>(api.myContracts()).value
        assertEquals("CT-2026-000123", contracts.single().contractNumber)
        assertEquals("Tecno Spark 20", contracts.single().terms?.deviceName)
        assertEquals(BigDecimal("130.55"), contracts.single().totalPayable)

        val sched = assertIs<ClientResult.Ok<List<com.ctm.credit.client.Installment>>>(api.schedule("c1")).value
        assertEquals(InstallmentStatus.PARTIAL, sched.single().status)
        assertEquals(LocalDate.of(2026, 2, 1), sched.single().dueDate)
        assertEquals(BigDecimal("23.52"), sched.single().remaining)

        val pays = assertIs<ClientResult.Ok<List<com.ctm.credit.client.PaymentRecord>>>(api.payments("c1")).value
        assertEquals("orange_money", pays.single().method)
        assertEquals(BigDecimal("20.00"), pays.single().amount)

        val policy = assertIs<ClientResult.Ok<com.ctm.credit.client.ClientCreditPolicy?>>(api.creditPolicy()).value!!
        assertEquals(listOf(30, 60, 90), policy.allowedDurations)
        assertEquals(BigDecimal("0.03"), policy.processingFeeRate)

        val merchants = assertIs<ClientResult.Ok<List<com.ctm.credit.client.MerchantAccount>>>(api.merchantAccounts()).value
        assertEquals("112233", merchants.single().merchantNumber)

        val agencies = assertIs<ClientResult.Ok<List<com.ctm.credit.client.AgencyInfo>>>(api.agencies()).value
        assertEquals("Agence Matadi", agencies.single().name)
    }

    @Test
    fun `catalogue handles RLS 403 restriction cleanly without crashing`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"permission denied"}"""))

        val res = api.catalogueItems()
        val ok = assertIs<ClientResult.Ok<CatalogueFetchResult>>(res)
        assertIs<CatalogueFetchResult.AccessRestricted>(ok.value)
    }

    @Test
    fun `submitDeviceReport and lookupDeviceLockByHardware send hardware telemetry and parse lock state`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"matched":true,"managed_device_id":"md-99","contract_id":"c-99","state":"locked","hard_violations":[],"soft_violations":["usb_debugging_enabled"]}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"matched":true,"contract_id":"c-99","contract_number":"CT-2026-000888","device_name":"Itel A60s","imei_masked":"3569 ••••• 0010","device_state":"locked","lock_reason":"payment_overdue","lock_provider":"android_enterprise","overdue_days":4,"penalty_outstanding_usd":"2.50","total_outstanding_usd":"45.00"}""",
            ),
        )

        val payload = com.ctm.credit.client.DeviceReportPayload(
            imei = "356923100000010",
            widevineIdHash = "ab12cd34",
            simHash = "simhash123",
            deviceModel = "Itel A6611L",
            androidVersion = "Android 12 (API 31)",
            appVersion = "1.0.2",
            isDeviceOwner = true,
            factoryResetBlocked = true,
            uninstallBlocked = true,
            userControlBlocked = true,
            frpEnabled = true,
            usbDebugging = false,
            developerOptions = false,
            unknownSources = true,
            rooted = false,
            bootloaderLocked = true,
            verifiedBootState = "green",
            mdmCompliant = true,
        )
        val reportRes = api.submitDeviceReport(payload)
        val reportOk = assertIs<ClientResult.Ok<com.ctm.credit.client.DeviceReportResult>>(reportRes).value
        assertTrue(reportOk.matched)
        assertEquals("locked", reportOk.state)
        assertEquals(listOf("usb_debugging_enabled"), reportOk.softViolations)
        val req1 = server.takeRequest()
        assertEquals("/functions/v1/api", req1.path)
        val body1 = req1.body.readUtf8()
        assertTrue(body1.contains("submit_device_report"))
        assertTrue(body1.contains("356923100000010"))
        assertTrue(body1.contains("ab12cd34"))

        val lookupRes = api.lookupDeviceLockByHardware(widevineIdHash = "ab12cd34", imei = null)
        val lookupOk = assertIs<ClientResult.Ok<com.ctm.credit.client.HardwareLockLookupResult>>(lookupRes).value
        assertTrue(lookupOk.matched)
        assertEquals("CT-2026-000888", lookupOk.contractNumber)
        assertEquals("locked", lookupOk.deviceState)
        assertEquals(BigDecimal("45.00"), lookupOk.totalOutstanding)
        val req2 = server.takeRequest()
        assertEquals("/functions/v1/device-check", req2.path)
        assertTrue(req2.body.readUtf8().contains("ab12cd34"))
    }

    private class InMemoryTokens(var access: String?, var refresh: String?) : TokenStore {
        override fun accessToken(): String? = access
        override fun refreshToken(): String? = refresh
        override fun save(accessToken: String, refreshToken: String) {
            access = accessToken
            refresh = refreshToken
        }
        override fun clear() {
            access = null
            refresh = null
        }
    }

    private object FakeFingerprint : DeviceFingerprint {
        override fun get(): String = "fp-test-1234"
    }
}
