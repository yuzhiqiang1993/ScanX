package com.yzq.scanx.sample

import android.graphics.Typeface
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yzq.scanx.sample.databinding.ActivityGenerateCodeBinding
import kotlinx.coroutines.launch

/**
 * 独立路由：二维码 / Logo 二维码 / 一维码 / 双码测试图生成与三引擎回环验码页
 */
class GenerateCodeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGenerateCodeBinding
    private val viewModel: GenerateCodeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityGenerateCodeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            val initialEngine = SampleEngineOption.fromFactoryClassName(
                intent.getStringExtra(MainActivity.EXTRA_FACTORY_CLASS)
            )
            viewModel.selectEngine(initialEngine)
        }

        applyWindowInsets()
        bindControls()
        observeStateAndEffects()
    }

    private fun applyWindowInsets() {
        val topBase = binding.generateToolbarContainer.paddingTop
        val bottomBase = binding.generateContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.generateRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.generateToolbarContainer.updatePadding(top = topBase + bars.top)
            binding.generateContent.updatePadding(bottom = bottomBase + bars.bottom)
            insets
        }
    }

    private fun bindControls() {
        binding.generateToolbar.setNavigationIcon(com.yzq.scanx.view.R.drawable.scanx_ic_back)
        binding.generateToolbar.setNavigationIconTint(getColor(R.color.sample_text_primary))
        binding.generateToolbar.setNavigationOnClickListener { clickedView ->
            finish()
        }
        binding.segGenCpp.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ZXING_CPP)
        }
        binding.segGenMlKit.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ML_KIT)
        }
        binding.segGenJava.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ZXING_JAVA)
        }
        binding.btnGenerateQr.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(applicationContext, inputText(), withLogo = false, isOneD = false)
        }
        binding.btnGenerateQrLogo.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(applicationContext, inputText(), withLogo = true, isOneD = false)
        }
        binding.btnGenerateBarcode.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(applicationContext, inputText(), withLogo = false, isOneD = true)
        }
        binding.btnGenerateMultiQr.setOnClickListener { clickedView ->
            viewModel.generateDualQrTestImage(inputText(), getString(R.string.sample_default_qr_text))
        }
        binding.btnVerifyDecode.setOnClickListener { clickedView ->
            viewModel.verifyGeneratedPreview(getString(R.string.sample_decode_failed))
        }
    }

    private fun observeStateAndEffects() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> renderState(state) }
                }
                launch {
                    viewModel.effects.collect { effect -> handleEffect(effect) }
                }
            }
        }
    }

    private fun renderState(state: GenerateCodeUiState) {
        applySegmentStyle(binding.segGenCpp, state.engine == SampleEngineOption.ZXING_CPP)
        applySegmentStyle(binding.segGenMlKit, state.engine == SampleEngineOption.ML_KIT)
        applySegmentStyle(binding.segGenJava, state.engine == SampleEngineOption.ZXING_JAVA)

        val bitmap = state.generatedBitmap
        binding.generatedPreviewCard.isVisible = bitmap != null
        if (bitmap != null) {
            binding.ivGeneratedCode.setImageBitmap(bitmap)
        }

        val verify = state.verifyResult
        binding.verifyResultBox.isVisible = verify != null
        if (verify != null) {
            binding.tvVerifyMeta.text = getString(
                R.string.sample_result_meta_fmt,
                verify.formatLabel,
                verify.semanticLabel,
                verify.sourceLabel,
                verify.engineTag,
            )
            binding.tvVerifyContent.text = verify.content
        }
    }

    private fun applySegmentStyle(view: TextView, selected: Boolean) {
        if (selected) {
            view.setBackgroundResource(R.drawable.bg_sample_segment_selected)
            view.setTextColor(getColor(R.color.sample_on_primary_container))
            view.setTypeface(null, Typeface.BOLD)
        } else {
            view.background = null
            view.setTextColor(getColor(R.color.sample_text_secondary))
            view.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun handleEffect(effect: MainEffect) {
        if (isFinishing || isDestroyed) {
            return
        }
        when (effect) {
            is MainEffect.ShowToastRes -> Toast.makeText(this, effect.messageResId, Toast.LENGTH_SHORT).show()
            is MainEffect.ShowToastText -> Toast.makeText(this, effect.message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun inputText(): String = binding.etEncodeInput.text?.toString().orEmpty()
}
