package com.music.wavr.ui.screens

import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.music.wavr.R

/**
 * The QR scanner [WavrLinkDialog] opens, held upright.
 *
 * The library's own [CaptureActivity] is declared `sensorLandscape` in its
 * manifest, and `ScanOptions.setOrientationLocked(false)` — which the dialog
 * sets, and must keep setting — means "follow the activity's declared
 * orientation" rather than "lock to however the phone is held". With no
 * activity of our own that declaration was the library's, so pairing meant
 * turning the phone sideways to scan a code off a TV.
 *
 * This subclass exists only to carry a different declaration: portrait in
 * the manifest, and the small square framing rect in
 * `res/layout/portrait_capture.xml`. Everything else — camera, decoding,
 * the result intent the dialog's `ScanContract` reads — is the library's,
 * untouched.
 */
class PortraitCaptureActivity : CaptureActivity() {

    override fun initializeContent(): DecoratedBarcodeView {
        setContentView(R.layout.portrait_capture)
        return findViewById<DecoratedBarcodeView>(R.id.portrait_barcode_scanner)
    }
}
