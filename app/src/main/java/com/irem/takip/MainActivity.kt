package com.irem.takip

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.irem.takip.ui.HomeFragment

class MainActivity : AppCompatActivity() {
    
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FiscalYearManager.initialize(this)
        com.irem.takip.data.repository.OfflineSyncManager.init(this)
        setContentView(R.layout.activity_main)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        if (savedInstanceState == null) loadFragment(HomeFragment(), "Ana Sayfa", false)
        
        setupNetworkListener()
    }
    
    private fun setupNetworkListener() {
        val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
            
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                // İnternet geldiğinde kuyruktaki işlemleri gönder
                lifecycleScope.launch {
                    com.irem.takip.data.repository.OfflineSyncManager.syncNow(this@MainActivity)
                }
            }
        }
        connectivityManager.registerNetworkCallback(request, networkCallback!!)
    }
    
    override fun onDestroy() {
        super.onDestroy()
        networkCallback?.let {
            val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager.unregisterNetworkCallback(it)
        }
    }

    fun loadFragment(fragment: Fragment, title: String, addToBackStack: Boolean = true) {
        supportActionBar?.title = title
        val tx = supportFragmentManager.beginTransaction().replace(R.id.fragment_container, fragment)
        if (addToBackStack) tx.addToBackStack(null)
        tx.commit()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    fun updateBackButton() {
        supportActionBar?.setDisplayHomeAsUpEnabled(supportFragmentManager.backStackEntryCount > 0)
    }

    fun updateSyncStatus(isSyncing: Boolean, pendingCount: Int) {
        runOnUiThread {
            val baseTitle = supportActionBar?.title?.toString()?.substringBefore(" (") ?: "Takip"
            if (isSyncing) {
                supportActionBar?.title = "$baseTitle (Senkronize ediliyor...)"
            } else if (pendingCount > 0) {
                supportActionBar?.title = "$baseTitle ($pendingCount bekleyen işlem)"
            } else {
                supportActionBar?.title = baseTitle
            }
        }
    }
}
