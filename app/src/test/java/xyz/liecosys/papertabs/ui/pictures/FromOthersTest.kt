// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FromOthersTest {
    @Test
    fun onlyOurOwnFilesAreRefused() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val own = context.packageName + ".fileprovider"
        val others = listOf("content://com.example.app.fileprovider/a", "content://media/b", "content://x.$own/c").map(Uri::parse)
        val ours = listOf("content://$own/a", "content://0@$own/a", "content://${own.uppercase()}/a", "file:///data/a").map(Uri::parse)
        assertEquals(others, fromOthers(context, listOf(null) + ours + others + null))
        assertEquals(MOST_AT_ONCE + 1, fromOthers(context, List(30) { Uri.parse("content://photos/$it") }).size)
    }
}
