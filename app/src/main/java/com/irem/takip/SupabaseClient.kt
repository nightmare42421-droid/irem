package com.irem.takip

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest

object SupabaseClientProvider {

    // Supabase URL ve Anon Key bilgilerinizi buraya girin
    private const val SUPABASE_URL = "https://jhcjgerkymmxlgmfwbis.supabase.co"
    private const val SUPABASE_ANON_KEY = "sb_publishable_B1BAZ6_rxBTzUvMx_YY5bw_hLq6jjtv"

    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = SUPABASE_URL,
            supabaseKey = SUPABASE_ANON_KEY
        ) {
            // "GoTrue" yerine güncel SDK'larda Auth modülü kullanılır
            install(Auth)
            install(Postgrest)
        }
    }
}
