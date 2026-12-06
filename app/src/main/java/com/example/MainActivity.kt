package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.example.apexscan.ApexScanApplication
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.apexscan.feature.navigation.ApexScanApp

class MainActivity : FragmentActivity() {

    private lateinit var viewModel: ApexScanViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ApexScanApplication
        viewModel = ViewModelProvider(
            this,
            ApexScanViewModel.Factory(app.container)
        )[ApexScanViewModel::class.java]

        setContent {
            ApexScanApp(viewModel = viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            viewModel.checkInactivityAutoLock()
        }
    }
}
