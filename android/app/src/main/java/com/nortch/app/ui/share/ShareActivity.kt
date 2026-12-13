package com.nortch.app.ui.share

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.nortch.app.island.Clips
import com.nortch.app.island.IslandEvents
import com.nortch.app.island.IslandHost
import com.nortch.app.island.Moment
import com.nortch.app.island.Shelf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * "Nortch Shelf" in every app's Share menu: whatever you share (photos, files,
 * links, text) lands on the island's shelf. No screen of its own — it saves and
 * the island shows it.
 */
class ShareActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = intent
        val uris = ArrayList<Uri>()
        if (i?.action == Intent.ACTION_SEND_MULTIPLE) {
            streams(i)?.let { uris += it }
        } else if (i?.action == Intent.ACTION_SEND) {
            stream(i)?.let { uris += it }
        }
        val text = i?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        scope.launch {
            var n = 0
            for (u in uris.take(Shelf.MAX)) if (Shelf.addUri(this@ShareActivity, u)) n++
            if (uris.isEmpty() && !text.isNullOrBlank()) {
                Shelf.addText(text)
                Clips.add(text)
                n = 1
            }
            if (IslandHost.current != null) IslandEvents.show(Moment.Saved(n))
            else Toast.makeText(this@ShareActivity, if (n > 0) "Saved to Nortch Shelf" else "Couldn't save that", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri>? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
}

/** Opened from the island's shelf "+": pick files to keep on the shelf. */
class PickActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1)
        } catch (_: Exception) {
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uris = ArrayList<Uri>()
        data?.clipData?.let { c -> for (k in 0 until c.itemCount) uris += c.getItemAt(k).uri }
        if (uris.isEmpty()) data?.data?.let { uris += it }
        if (resultCode != RESULT_OK || uris.isEmpty()) {
            finish()
            return
        }
        scope.launch {
            var n = 0
            for (u in uris.take(Shelf.MAX)) if (Shelf.addUri(this@PickActivity, u)) n++
            IslandEvents.show(Moment.Saved(n))
            finish()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
