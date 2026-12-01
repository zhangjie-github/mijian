package com.mijian.keepass.debug

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import com.mijian.keepass.R

/**
 * 仅 Debug 版本可用：用原生 EditText 验证 Android Autofill 服务。
 */
class AutofillTestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_autofill_test)
        findViewById<android.widget.Button>(R.id.login_button).setOnClickListener {
            Toast.makeText(this, "表单已提交（测试）", Toast.LENGTH_SHORT).show()
        }
    }
}
