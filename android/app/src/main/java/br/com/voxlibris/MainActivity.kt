package br.com.voxlibris

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.ui.VoxLibrisApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val night = CatalogDatabase.readNightSync(this)
        StartupTheme.prepareBeforeSuper(this, night)
        super.onCreate(savedInstanceState)
        StartupTheme.applyEdgeToEdge(this, night)
        setContent { VoxLibrisApp(viewModel()) }
    }
}
