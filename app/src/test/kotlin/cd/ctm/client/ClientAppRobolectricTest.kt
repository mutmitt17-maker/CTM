package cd.ctm.client

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.mdm.CtmDeviceAdminReceiver
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.DeviceMdmLogStore
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.model.CongoPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ClientAppRobolectricTest {

    @Test
    fun `app name and least-privilege manifest permissions are configured for CTM Client`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("CTM Client", context.getString(R.string.app_name))

        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(Manifest.permission.INTERNET in perms)
        assertTrue(Manifest.permission.ACCESS_NETWORK_STATE in perms)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in perms)
        assertTrue(Manifest.permission.READ_PHONE_STATE in perms)
        assertFalse(Manifest.permission.CAMERA in perms)
    }

    @Test
    fun `reminder preferences store and clear next installment snapshot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ReminderPreferences(context)

        prefs.setEnabled(false)
        prefs.setLeadDays(2)
        val loaded = prefs.load()
        assertFalse(loaded.enabled)
        assertEquals(2, loaded.leadDays)

        val today = LocalDate.of(2026, 5, 10)
        prefs.markNotifiedToday(today)
        assertEquals(today.toString(), prefs.load().lastNotifiedDate)

        prefs.clearContractCache()
        assertNull(prefs.load().contractNumber)
        assertNull(prefs.load().lastNotifiedDate)
    }

    @Test
    fun `drc phone normalizer handles local 08 and 09 formats in android runtime`() {
        assertEquals("+243812345678", CongoPhone.normalizeDrcInput("0812345678"))
        assertEquals("+243991234567", CongoPhone.normalizeDrcInput("099 123 4567"))
        assertEquals("+243850000001", CongoPhone.normalizeDrcInput("+243850000001"))
    }

    @Test
    fun `device owner manager enforces restrictions during active credit and clears on released`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val shadowDpm = Shadows.shadowOf(dpm)
        val admin = CtmDeviceAdminReceiver.componentName(context)
        shadowDpm.setActiveAdmin(admin)
        shadowDpm.setDeviceOwner(admin)

        val manager = CtmDeviceOwnerManager(context)
        assertTrue(manager.inspect().isDeviceOwner)

        val contract = ContractSummary(
            id = "c1",
            loanApplicationId = "a1",
            version = 1,
            contractNumber = "CT-2026-000123",
            status = "active",
            startDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 6, 1),
            interestRate = BigDecimal("0.08"),
            totalPayable = BigDecimal("200.00"),
            terms = null,
        )
        val lockedDetail = ContractDetail(
            profile = null,
            contract = contract,
            allContracts = listOf(contract),
            status = ContractStatus(
                currency = "USD",
                contractStatus = "active",
                deviceState = "locked",
                statusColor = "#C0392B",
                lockReason = "payment_overdue",
                lockProvider = "android_enterprise",
                overdueDays = 5,
                penaltyOutstanding = BigDecimal("4.00"),
                totalOutstanding = BigDecimal("104.00"),
                openTask = null,
            ),
            schedule = emptyList(),
            payments = emptyList(),
            penalties = emptyList(),
            closureDocuments = emptyList(),
        )

        manager.syncWithContractState(activity = null, detail = lockedDetail)
        val afterLock = manager.inspect()
        val logDump = manager.logs.list().joinToString("; ") { "${it.tag}:${it.message}" }
        assertTrue("factoryResetBlocked false. Logs=$logDump", afterLock.factoryResetBlocked)
        assertTrue(afterLock.usbDebuggingBlocked)
        assertTrue(afterLock.unknownSourcesBlocked)
        assertTrue(afterLock.addUserBlocked)
        assertTrue(afterLock.physicalMediaBlocked)
        assertTrue(afterLock.usbTransferBlocked)
        assertTrue(afterLock.uninstallBlocked)
        assertTrue(dpm.isLockTaskPermitted(context.packageName))

        val unlockedDetail = lockedDetail.copy(
            status = lockedDetail.status.copy(deviceState = "unlocked"),
        )
        manager.syncWithContractState(activity = null, detail = unlockedDetail)
        val afterUnlock = manager.inspect()
        assertTrue(afterUnlock.factoryResetBlocked)
        assertTrue(afterUnlock.uninstallBlocked)
        assertFalse(dpm.isLockTaskPermitted(context.packageName))

        val releasedDetail = lockedDetail.copy(
            contract = contract.copy(status = "closed"),
            status = lockedDetail.status.copy(
                contractStatus = "closed",
                deviceState = "released",
                totalOutstanding = BigDecimal.ZERO,
            ),
        )
        manager.syncWithContractState(activity = null, detail = releasedDetail)
        val afterRelease = manager.inspect()
        assertFalse(afterRelease.factoryResetBlocked)
        assertFalse(afterRelease.usbDebuggingBlocked)
        assertFalse(afterRelease.addUserBlocked)
        assertFalse(afterRelease.physicalMediaBlocked)
        assertFalse(afterRelease.usbTransferBlocked)
        assertFalse(afterRelease.uninstallBlocked)
    }

    @Test
    fun `mdm log store keeps newest entries first`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = DeviceMdmLogStore(context)
        store.clear()
        store.append("DPC", "Premier événement")
        store.append("LOCK", "Deuxième événement")

        val entries = store.list()
        assertEquals(2, entries.size)
        assertEquals("LOCK", entries[0].tag)
        assertEquals("Deuxième événement", entries[0].message)
        assertEquals("DPC", entries[1].tag)
    }

    @Test
    fun `offline lock store persists locked contract and clears when unlocked or released`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_offline_lock", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = cd.ctm.client.mdm.OfflineLockStateStore(prefs)

        assertFalse(store.isLocked())

        val contract = ContractSummary(
            id = "c-lock",
            loanApplicationId = "a-lock",
            version = 1,
            contractNumber = "CT-2026-000999",
            status = "active",
            startDate = LocalDate.of(2026, 2, 1),
            endDate = LocalDate.of(2026, 7, 1),
            interestRate = BigDecimal("0.08"),
            totalPayable = BigDecimal("180.00"),
            terms = com.ctm.credit.client.DeviceTermsSnapshot("Tecno Spark 50", "352455871033213", null, 3, 5, true),
        )
        val lockedDetail = ContractDetail(
            profile = null,
            contract = contract,
            allContracts = listOf(contract),
            status = ContractStatus(
                currency = "USD",
                contractStatus = "active",
                deviceState = "locked",
                statusColor = "#C0392B",
                lockReason = "payment_overdue",
                lockProvider = "android_enterprise",
                overdueDays = 6,
                penaltyOutstanding = BigDecimal("5.00"),
                totalOutstanding = BigDecimal("95.00"),
                openTask = null,
            ),
            schedule = emptyList(),
            payments = emptyList(),
            penalties = emptyList(),
            closureDocuments = emptyList(),
        )

        store.syncFromServer(lockedDetail)
        val snap = store.loadLockedSnapshot(nowEpochSec = 1_700_000_000L)
        assertTrue(snap != null)
        assertEquals("CT-2026-000999", snap!!.contractNumber)
        assertEquals(BigDecimal("95.00"), snap.totalOutstanding)

        // Déverrouillage temporaire accordé par PIN jusqu'à 1_700_086_400L
        store.grantTemporaryUnlock(1_700_086_400L)
        assertNull(store.loadLockedSnapshot(nowEpochSec = 1_700_010_000L))
        // Passé l'expiration du PIN temporaire, le verrouillage revient automatiquement
        assertTrue(store.isLocked(nowEpochSec = 1_700_090_000L))

        val unlockedDetail = lockedDetail.copy(
            status = lockedDetail.status.copy(deviceState = "unlocked"),
        )
        store.syncFromServer(unlockedDetail)
        assertFalse(store.isLocked(nowEpochSec = 1_700_090_000L))
    }

    @Test
    fun `offline pin verifier handles missing secret and validates real hmac totp code`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_offline_pin", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val verifier = cd.ctm.client.mdm.OfflinePinVerifier(prefs)

        assertFalse(verifier.hasProvisionedSecret())
        assertEquals(
            cd.ctm.client.mdm.OfflinePinResult.NoSecretProvisioned,
            verifier.verify("12345678", nowEpochSec = 1_700_000_000L),
        )

        val secret = ByteArray(32) { idx -> (idx + 7).toByte() }
        verifier.provisionSecret(secret)
        assertTrue(verifier.hasProvisionedSecret())

        val step = 1_700_000_000L / cd.ctm.client.mdm.OfflinePinVerifier.STEP_SECONDS
        val expectedCode = cd.ctm.client.mdm.OfflinePinVerifier.computeTotpCode(secret, step)

        val ok = verifier.verify(expectedCode, nowEpochSec = 1_700_000_000L)
        assertTrue(ok is cd.ctm.client.mdm.OfflinePinResult.Valid)
        assertEquals(
            cd.ctm.client.mdm.OfflinePinResult.Invalid,
            verifier.verify("00000000", nowEpochSec = 1_700_000_000L),
        )
    }

    @Test
    fun `device owner manager builds android enterprise provisioning component and qr template`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = CtmDeviceOwnerManager(context)
        assertEquals(
            "${context.packageName}/cd.ctm.client.mdm.CtmDeviceAdminReceiver",
            manager.adminComponentFlattened(),
        )
        val qr = manager.buildAndroidEnterpriseQrJson("https://ctm.cd/apk/ctm-client.apk")
        assertTrue(qr.contains("PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME"))
        assertTrue(qr.contains("PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED"))
        assertTrue(qr.contains("https://ctm.cd/apk/ctm-client.apk"))

        val pm = context.packageManager
        val getMode = android.content.Intent(DevicePolicyManager.ACTION_GET_PROVISIONING_MODE)
        val compliance = android.content.Intent(DevicePolicyManager.ACTION_ADMIN_POLICY_COMPLIANCE)
        assertTrue(pm.queryIntentActivities(getMode, 0).isNotEmpty())
        assertTrue(pm.queryIntentActivities(compliance, 0).isNotEmpty())
    }

    @Test
    fun `frp parser validates numeric google user ids and rejects raw emails`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = CtmDeviceOwnerManager(context)
        manager.logs.clear()

        val parsed = manager.parseConfiguredFrpAccountIds(
            "109876543210987654321, admin@gmail.com, people/112233445566778899001",
        )
        assertEquals(
            listOf("109876543210987654321", "112233445566778899001"),
            parsed,
        )
        assertTrue(manager.logs.list().any { it.tag == "FRP" && it.message.contains("admin@gmail.com") })
    }

    @Test
    fun `device owner manager sets and clears enterprise frp policy and user control block`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val shadowDpm = Shadows.shadowOf(dpm)
        val admin = CtmDeviceAdminReceiver.componentName(context)
        shadowDpm.setActiveAdmin(admin)
        shadowDpm.setDeviceOwner(admin)

        val manager = CtmDeviceOwnerManager(context)
        manager.logs.clear()
        assertTrue(
            manager.applyActiveFinancingPolicies(
                allowLockTask = false,
                enforceDebuggingBlock = false,
                frpAccountIds = listOf("109876543210987654321"),
            ),
        )
        val snap = manager.inspect()
        assertTrue(snap.factoryResetBlocked)
        assertTrue(snap.uninstallBlocked)
        assertTrue(
            snap.frpEnabled ||
                manager.logs.list().any { it.tag == "FRP" && it.message.contains("activée") },
        )

        assertTrue(manager.releaseFinancingPolicies(activity = null))
        val afterRelease = manager.inspect()
        assertFalse(afterRelease.userControlBlocked)
        assertFalse(afterRelease.frpEnabled)
        assertEquals(0, afterRelease.frpAccountsCount)
        assertTrue(manager.logs.list().any { it.tag == "RELEASE" })
    }

    @Test
    fun `direct boot protected store persists lock fallback and hardware lookup state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_direct_boot", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = cd.ctm.client.mdm.DeviceProtectedStateStore(prefs)

        assertFalse(store.load().isEnrolled)
        assertFalse(store.load().isLocked)
        assertNull(store.load().toContractDetailFallback())

        store.syncFromHardwareLookup(
            com.ctm.credit.client.HardwareLockLookupResult(
                matched = true,
                contractId = "c-hw-1",
                contractNumber = "CT-2026-000555",
                deviceName = "Itel A60s",
                imeiMasked = "3569 ••••• 0010",
                deviceState = "locked",
                lockReason = "payment_overdue",
                lockProvider = "android_enterprise",
                overdueDays = 5,
                penaltyOutstanding = BigDecimal("2.00"),
                totalOutstanding = BigDecimal("40.00"),
            ),
        )
        val loaded = store.load()
        assertTrue(loaded.isEnrolled)
        assertTrue(loaded.isLocked)
        assertTrue(loaded.enforceDebuggingBlock)
        assertEquals("CT-2026-000555", loaded.contractNumber)
        val fallback = loaded.toContractDetailFallback()
        assertTrue(fallback != null)
        assertEquals("locked", fallback!!.status.deviceState)

        store.clearContractState()
        assertFalse(store.load().isEnrolled)
        assertFalse(store.load().isLocked)
    }

    @Test
    fun `logout is completely blocked when device owner is active`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val shadowDpm = Shadows.shadowOf(dpm)
        val admin = CtmDeviceAdminReceiver.componentName(context)
        shadowDpm.setActiveAdmin(admin)
        shadowDpm.setDeviceOwner(admin)

        val container = ClientAppContainer(context)
        assertFalse(container.logout())
        assertTrue(container.deviceOwnerManager.logs.list().any { it.tag == "LOGOUT" })
    }
}

