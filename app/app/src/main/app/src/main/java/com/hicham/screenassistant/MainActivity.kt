package com.hicham.screenassistant

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.content.Intent
import android.media.projection.MediaProjectionManager

class MainActivity : Activity() {
    private val requestCode = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(30, 60, 30, 30)

        val title = TextView(this)
        title.text = "Hicham AI Scanner"
        title.textSize = 24f
        layout.addView(title)

        val button = Button(this)
        button.text = "بدء قراءة شاشة Pocket Option"
        layout.addView(button)

        button.setOnClickListener {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE)
                as MediaProjectionManager
            startActivityForResult(
                manager.createScreenCaptureIntent(),
                requestCode
            )
        }

        setContentView(layout)
    }
}
