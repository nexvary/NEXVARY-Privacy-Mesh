package com.nexvary.privacymesh

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class IdentityQrTest {
    @Test fun encodedIdentityIsReadWithoutCaseOrPunctuationChanges() {
        val id = "nx-aAbB0123456789-_cCdDxyzZ"
        val size = 320
        val matrix = QRCodeWriter().encode("nexvary:identity:$id", BarcodeFormat.QR_CODE,size,size)
        val pixels = IntArray(size*size) { if (matrix[it%size,it/size]) 0xff000000.toInt() else -1 }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size,size,pixels)))
        assertEquals(id,Backup.qrIdentity(QRCodeReader().decode(bitmap).text))
    }
}
