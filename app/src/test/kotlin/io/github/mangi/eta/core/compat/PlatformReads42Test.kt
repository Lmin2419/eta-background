package io.github.mangi.eta.core.compat

import android.os.Bundle
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], application = android.app.Application::class)
class PlatformReads42Test {
    @Test fun rejectsMismatchedParcelTypes() {
        val data = Bundle().apply {
            putParcelable("fd", Bundle())
            putParcelableArrayList("list", arrayListOf(Bundle(), android.net.Uri.EMPTY))
        }
        assertNull(data.parcelOrNull("fd", ParcelFileDescriptor::class.java))
        assertNull(data.parcelsOrNull("list", Bundle::class.java))
        data.putParcelableArrayList("list", arrayListOf(Bundle().apply { putInt("n", 17) }))
        assertEquals(17, data.parcelsOrNull("list", Bundle::class.java)!!.single().getInt("n"))
    }
    @Test fun boundedReadLeavesNextByteAndHandlesPartialStreams() {
        val source = ByteArray(10001) { it.toByte() }
        val input = object : ByteArrayInputStream(source) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(31, len))
        }
        assertEquals(0, input.readAtMost(0).size)
        assertArrayEquals(source.copyOf(8999), input.readAtMost(8999))
        assertArrayEquals(source.copyOfRange(8999, source.size), input.readAtMost(Int.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { input.readAtMost(-1) }
    }
}
