package com.yzq.scanx.sample

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanResult
import com.yzq.scanx.sample.databinding.FragmentScanDemoBinding
import com.yzq.scanx.view.ScanBarcodeContract

/**
 * 演示在 Fragment 中通过 `ScanBarcodeContract` 直接完成扫码与结果回调（无需 Activity 转发）
 */
class ScanDemoFragment : Fragment() {

    private var _binding: FragmentScanDemoBinding? = null

    private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
        if (!isAdded) {
            return@registerForActivityResult
        }
        val currentBinding = _binding ?: return@registerForActivityResult
        when (result) {
            is ScanResult.Success -> {
                currentBinding.tvFragmentResult.text = getString(
                    R.string.sample_fragment_result_fmt,
                    result.data.format.name,
                    result.data.content,
                )
            }

            ScanResult.Cancelled -> {
                currentBinding.tvFragmentResult.setText(R.string.sample_cancelled)
            }

            is ScanResult.Error -> {
                currentBinding.tvFragmentResult.text = result.error.toString()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val viewBinding = FragmentScanDemoBinding.inflate(inflater, container, false)
        _binding = viewBinding
        return viewBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding = _binding ?: return
        val factoryClass = arguments?.getString(ARG_FACTORY_CLASS)
        val fullScreen = arguments?.getBoolean(ARG_FULL_SCREEN, true) ?: true

        viewBinding.btnFragmentLaunchScan.setOnClickListener { clickedView ->
            scanLauncher.launch(
                ScanConfig.create {
                    fullScreenScan(fullScreen)
                    decoderFactoryClassName(factoryClass)
                }
            )
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_FACTORY_CLASS = "arg_factory_class"
        private const val ARG_FULL_SCREEN = "arg_full_screen"

        fun newInstance(factoryClassName: String?, fullScreenScan: Boolean): ScanDemoFragment {
            return ScanDemoFragment().apply {
                arguments = bundleOf(
                    ARG_FACTORY_CLASS to factoryClassName,
                    ARG_FULL_SCREEN to fullScreenScan,
                )
            }
        }
    }
}
