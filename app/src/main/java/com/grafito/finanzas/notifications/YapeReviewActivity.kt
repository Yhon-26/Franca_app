package com.grafito.finanzas.notifications

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import android.os.Bundle
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grafito.finanzas.model.FinanceViewModel
import com.grafito.finanzas.model.YapePaymentsViewModel
import com.grafito.finanzas.ui.components.ProvideFrancaSounds
import com.grafito.finanzas.ui.screens.ReviewYape
import com.grafito.finanzas.ui.components.FrancaProtectedContent
import com.grafito.finanzas.ui.theme.FrancaWindowTheme

class YapeReviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.data?.schemeSpecificPart ?: run { finish(); return }
        setContent {
            ProvideFrancaSounds {
                FrancaWindowTheme(window) {
                    FrancaProtectedContent(this@YapeReviewActivity) {
                        val vm: FinanceViewModel = viewModel()
                        val yape: YapePaymentsViewModel = viewModel(factory = YapePaymentsViewModel.Factory)
                        val data by vm.state.collectAsStateWithLifecycle()
                        val loadError by vm.loadError.collectAsStateWithLifecycle()
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            if (loadError || data.isLoaded) {
                                ReviewYape(id, yape, data.accounts, data.categories, data.defaultAccountId, data.transactions, loadError = loadError) { message ->
                                    if (message != null) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                                    finish()
                                }
                            } else {
                                Box(Modifier.safeDrawingPadding().padding(20.dp), contentAlignment = Alignment.TopCenter) {
                                    FrancaSkeleton(SkeletonLayout.FORM, Modifier.widthIn(max = 580.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
