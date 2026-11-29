package br.com.voxlibris

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.ui.ReaderViewModel
import br.com.voxlibris.ui.SilentReaderScreen

class ReaderActivity : FragmentActivity() {
    private val model: ReaderViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        val night = CatalogDatabase.readNightSync(this)
        StartupTheme.prepareBeforeSuper(this, night)
        // The publication opens asynchronously. Restore the session explicitly from Room instead
        // of letting FragmentActivity recreate Readium fragments without their Publication.
        super.onCreate(null)
        StartupTheme.applyEdgeToEdge(this, night)
        val bookId = intent.getStringExtra("bookId")
        if (bookId == null) { finish(); return }
        model.load(bookId)
        setContent { SilentReaderScreen(this, model, bookId) }
    }
    override fun onStart() {
        super.onStart()
        model.foreground()
    }
    override fun onStop() {
        // Rotation keeps the ViewModel and the media service; leaving the screen (screen off,
        // another app or the car) keeps prepared playback and pauses immediate narration safely.
        if (!isChangingConfigurations) model.background()
        super.onStop()
    }
}
