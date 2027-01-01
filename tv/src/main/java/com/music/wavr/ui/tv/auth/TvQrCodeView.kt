package com.music.wavr.ui.tv.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Pairing QR rendered with ZXing (already a TV dependency).
 *
 * This used to draw a hand-rolled encoder's matrix. That encoder treated
 * version 4+ payloads as a single Reed-Solomon block, but the QR spec splits
 * those versions into multiple interleaved blocks — and a pairing payload
 * (`wavr://pair?kind=tv&host=…&code=…`, ~55 bytes) is version 4, so the code
 * on the TV could not be scanned by any reader. ZXing gets the block
 * interleaving, mask choice and format bits right by construction.
 */
@Composable
fun TvQrCodeView(
    content: String,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    quietZone: Int = 4,
) {
    val matrix = remember(content) {
        runCatching {
            QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN to 0,
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                ),
            )
        }.getOrNull()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White)
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (matrix != null) {
            Canvas(modifier = Modifier.size(size - 20.dp)) {
                val cellSize = this.size.width / (matrix.width + quietZone * 2)
                for (r in 0 until matrix.height) {
                    for (c in 0 until matrix.width) {
                        if (matrix.get(c, r)) {
                            drawRect(
                                color = Color(0xFF08080B),
                                topLeft = Offset((c + quietZone) * cellSize, (r + quietZone) * cellSize),
                                // Slight overlap so no hairline gaps appear
                                // between modules at TV scaling.
                                size = Size(cellSize + 0.5f, cellSize + 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}
