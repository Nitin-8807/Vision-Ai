package com.nitin.vision

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream

class CameraVisionActivity : Activity() {

    companion object {
        const val REQ_CAMERA = 2001
        var onImageCaptured: ((String?) -> Unit)? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        if (cameraIntent.resolveActivity(packageManager) != null) {
            startActivityForResult(cameraIntent, REQ_CAMERA)
        } else {
            onImageCaptured?.invoke(null)
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAMERA && resultCode == RESULT_OK) {
            @Suppress("DEPRECATION")
            val bitmap = data?.extras?.get("data") as? Bitmap
            if (bitmap != null) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
                val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                onImageCaptured?.invoke(base64)
            } else {
                onImageCaptured?.invoke(null)
            }
        } else {
            onImageCaptured?.invoke(null)
        }
        finish()
    }
}
