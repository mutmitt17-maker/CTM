package com.ctm.credit.http.client

import com.ctm.credit.client.AgencyInfo
import com.ctm.credit.client.CatalogueFetchResult
import com.ctm.credit.client.ClientAccountSession
import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientCreditPolicy
import com.ctm.credit.client.ClientLoanApplication
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.ClientTokens
import com.ctm.credit.client.ClosureDocument
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.CustomerProfile
import com.ctm.credit.client.Installment
import com.ctm.credit.client.MerchantAccount
import com.ctm.credit.client.PaymentRecord
import com.ctm.credit.client.PenaltyRecord
import com.ctm.credit.network.ApiErrorKind
import com.ctm.credit.network.ApiException
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Implémentation HTTP réelle de [ClientApi] contre Supabase. */
class HttpClientApi(
    private val http: ClientSupabaseHttp,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ClientApi {

    override suspend fun requestOtp(phone: String): ClientResult<Unit> = runOtp {
        http.sendOtp(phone)
        Unit
    }

    override suspend fun verifyOtp(phone: String, code: String): ClientResult<ClientTokens> = runOtp {
        ClientMappers.toTokens(http.verifyOtp(phone, code))
    }

    override suspend fun me(): ClientResult<ClientAccountSession> = runCall {
        val obj = http.callApi("me")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw ApiException(ApiErrorKind.SERVER, "Réponse inattendue pour me.")
        ClientMappers.toSession(obj)
    }

    override suspend fun myProfile(): ClientResult<CustomerProfile?> = runCall {
        val arr = http.rest("customer?select=id,phone_number,first_name,last_name,address,city,status&limit=1")
        if (arr.size() == 0) null else ClientMappers.toCustomerProfile(arr[0].asJsonObject)
    }

    override suspend fun myContracts(): ClientResult<List<ContractSummary>> = runCall {
        val arr = http.rest(
            "loan_contract?select=id,loan_application_id,version,contract_number,start_date,end_date,interest_rate,total_payable,status,terms_snapshot&order=created_at.desc",
        )
        ClientMappers.toContracts(arr)
    }

    override suspend fun myApplications(): ClientResult<List<ClientLoanApplication>> = runCall {
        val arr = http.rest(
            "loan_application?select=id,inventory_item_id,total_price,down_payment,financed_amount,processing_fee,interest_amount,installment_count,duration_days,installment_frequency,status&order=created_at.desc",
        )
        ClientMappers.toApplications(arr)
    }

    override suspend fun schedule(contractId: String): ClientResult<List<Installment>> = runCall {
        val arr = http.rest(
            "repayment_schedule?contract_id=eq.$contractId&select=id,installment_number,due_date,amount_due,amount_paid,interest_fee_due,principal_due,interest_fee_paid,principal_paid,status&order=installment_number.asc",
        )
        ClientMappers.toSchedule(arr)
    }

    override suspend fun payments(contractId: String): ClientResult<List<PaymentRecord>> = runCall {
        val arr = http.rest(
            "payment?contract_id=eq.$contractId&select=id,external_transaction_id,amount,payment_method,status,created_at&order=created_at.desc",
        )
        ClientMappers.toPayments(arr)
    }

    override suspend fun penalties(contractId: String): ClientResult<List<PenaltyRecord>> = runCall {
        val arr = http.rest(
            "penalty?contract_id=eq.$contractId&select=id,installment_id,accrued_amount,paid_amount,waived_amount,last_accrued_on&order=last_accrued_on.desc",
        )
        ClientMappers.toPenalties(arr)
    }

    override suspend fun contractStatus(contractId: String): ClientResult<ContractStatus> = runCall {
        val params = JsonObject().apply { addProperty("p_contract", contractId) }
        val obj = http.callApi("contract_status", params)?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw ApiException(ApiErrorKind.SERVER, "Statut du contrat introuvable.")
        ClientMappers.toContractStatus(obj)
    }

    override suspend fun merchantAccounts(): ClientResult<List<MerchantAccount>> = runCall {
        val arr = http.rest(
            "merchant_account?select=provider,merchant_number,display_name,active&order=provider.asc",
        )
        ClientMappers.toMerchantAccounts(arr)
    }

    override suspend fun creditPolicy(): ClientResult<ClientCreditPolicy?> = runCall {
        val arr = http.rest(
            "credit_policy?select=down_payment_min_pct,down_payment_max_pct,allowed_durations,processing_fee_rate,interest_rate_per_30_days,penalty_rate_per_day,grace_days,lock_after_days_overdue,penalty_cap_rate&limit=1",
        )
        if (arr.size() == 0) null else ClientMappers.toCreditPolicy(arr[0].asJsonObject)
    }

    override suspend fun catalogueItems(): ClientResult<CatalogueFetchResult> = withContext(io) {
        try {
            val arr = http.rest(
                "inventory_item?status=eq.in_stock&select=id,brand,model,color,retail_price,min_down_payment_pct&order=brand.asc,model.asc",
            )
            val items = ClientMappers.toCatalogueItems(arr)
            if (items.isEmpty()) {
                // Note : la politique RLS actuelle sur `inventory_item` masque les lignes au rôle `client`.
                ClientResult.Ok(
                    CatalogueFetchResult.AccessRestricted(
                        "Aucun appareil visible pour le compte client : la politique RLS de `inventory_item` restreint actuellement le catalogue aux agents et distributeurs (voir CLIENT_BACKEND_GAPS.md).",
                    ),
                )
            } else {
                ClientResult.Ok(CatalogueFetchResult.Items(items))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.kind == ApiErrorKind.FORBIDDEN) {
                ClientResult.Ok(
                    CatalogueFetchResult.AccessRestricted(
                        "Accès au catalogue restreint côté serveur pour le rôle client (voir CLIENT_BACKEND_GAPS.md).",
                    ),
                )
            } else {
                ClientResult.Failure(ClientErrorMessages.forException(e))
            }
        } catch (e: Exception) {
            ClientResult.Failure(e.message ?: "Erreur inattendue.")
        }
    }

    override suspend fun agencies(): ClientResult<List<AgencyInfo>> = runCall {
        val arr = http.rest("agency?select=id,name,region&order=name.asc")
        ClientMappers.toAgencies(arr)
    }

    override suspend fun closureDocuments(contractId: String): ClientResult<List<ClosureDocument>> = runCall {
        val arr = http.rest(
            "closure_document?contract_id=eq.$contractId&select=id,doc_type,document_number,status,document_path&order=created_at.desc",
        )
        ClientMappers.toClosureDocuments(arr)
    }

    private suspend fun <T> runCall(block: () -> T): ClientResult<T> = withContext(io) {
        try {
            ClientResult.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            ClientResult.Failure(ClientErrorMessages.forException(e))
        } catch (e: Exception) {
            ClientResult.Failure(e.message ?: "Erreur inattendue.")
        }
    }

    private suspend fun <T> runOtp(block: () -> T): ClientResult<T> = withContext(io) {
        try {
            ClientResult.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            ClientResult.Failure(ClientErrorMessages.forOtp(e))
        } catch (e: Exception) {
            ClientResult.Failure(e.message ?: "Erreur inattendue.")
        }
    }
}
