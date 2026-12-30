package com.yzq.zxing.sample

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.yzq.zxing.sample.databinding.ActivityFragmentScanBinding

/**
 * 承载 [ScanDemoFragment] 的演示宿主页面
 */
class FragmentScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFragmentScanBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityFragmentScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val topBase = binding.fragmentToolbar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.fragmentHostRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.fragmentToolbar.updatePadding(top = topBase + bars.top)
            insets
        }

        binding.fragmentToolbar.setNavigationIcon(com.yzq.zxing.view.R.drawable.zxing_ic_back)
        binding.fragmentToolbar.setNavigationOnClickListener { clickedView ->
            finish()
        }

        if (savedInstanceState == null) {
            val fragment = ScanDemoFragment.newInstance(
                factoryClassName = intent.getStringExtra(MainActivity.EXTRA_FACTORY_CLASS),
                fullScreenScan = intent.getBooleanExtra(MainActivity.EXTRA_FULL_SCREEN, true),
            )
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit()
        }
    }
}
