package io.github.hnsiri.spamless

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

// Placeholder screen; the real one comes in Task 7.
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { setText(R.string.app_name) })
    }
}
