"""Offline unit tests for cinecode_cloud_gpu (provider router + HF ZeroGPU adapter)."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import hf_zerogpu_adapter as hfa  # noqa: E402
import provider_router as pr  # noqa: E402


class TestCloudGpu(unittest.TestCase):
    def test_no_personal_urls_and_all_four_providers(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            router = pr.CloudGpuRouter(
                env_path=Path(td) / "missing.env",
                kaggle_env_path=Path(td) / "missing2.env",
            )
            self.assertEqual(
                router.get_spec("kaggle_t4x2").entry_url,
                "https://www.kaggle.com/code",
            )
            self.assertEqual(
                router.get_spec("google_colab").entry_url,
                "https://colab.research.google.com",
            )
            self.assertTrue(router.get_spec("kaggle_t4x2").requires_gpu_shutdown)
            self.assertTrue(router.get_spec("google_colab").requires_gpu_shutdown)
            self.assertFalse(router.get_spec("google_flow").requires_gpu_shutdown)
            self.assertNotIn("shriramnag", router.get_spec("kaggle_t4x2").entry_url.lower())

    def test_cooldown_and_failover_chain(self) -> None:
        now = [1000.0]
        with tempfile.TemporaryDirectory() as td:
            env = Path(td) / "cloud_gpu.env"
            env.write_text("HF_ZEROGPU_SPACE_URL=https://example-space.hf.space\n", encoding="utf-8")
            router = pr.CloudGpuRouter(env_path=env, kaggle_env_path=Path(td) / "none.env", clock=lambda: now[0])
            chain = router.choose_provider_chain()
            self.assertEqual(chain, ["google_flow", "kaggle_t4x2", "google_colab", "hf_zerogpu"])

            router.mark_cooldown("google_flow", seconds=60)
            self.assertEqual(router.choose_provider_chain()[0], "kaggle_t4x2")

            now[0] += 61.0
            self.assertEqual(router.choose_provider_chain()[0], "google_flow")

            # Voice clone / ref favors Kaggle & Colab first
            self.assertEqual(router.choose_provider_chain(needs_voice_clone_or_ref=True)[0], "kaggle_t4x2")

    def test_url_allowlist(self) -> None:
        with self.assertRaises(ValueError):
            pr.validate_provider_url("kaggle_t4x2", "https://evil.example.com/code")
        with self.assertRaises(ValueError):
            pr.validate_provider_url("google_colab", "https://evil.example.com")
        with self.assertRaises(ValueError):
            hfa.validate_hf_url("http://insecure.hf.space")

    def test_hf_zerogpu_adapter_429_coldstart_and_ok(self) -> None:
        a_429 = hfa.HfZeroGpuAdapter(
            space_url="https://demo.hf.space",
            requester=lambda *_: (429, "ZeroGPU quota exceeded"),
        )
        res_429 = a_429.submit_job("rainy night")
        self.assertFalse(res_429.ok)
        self.assertTrue(res_429.retryable)

        a_cold = hfa.HfZeroGpuAdapter(
            space_url="https://demo.hf.space",
            requester=lambda *_: (503, "Space is loading"),
        )
        res_cold = a_cold.submit_job("rainy night")
        self.assertFalse(res_cold.ok)
        self.assertTrue(res_cold.cold_start)
        self.assertTrue(res_cold.retryable)

        a_ok = hfa.HfZeroGpuAdapter(
            space_url="https://demo.hf.space",
            requester=lambda *_: (200, json.dumps({"data": [{"url": "https://demo.hf.space/out.mp4"}]})),
        )
        res_ok = a_ok.submit_job("rainy night")
        self.assertTrue(res_ok.ok)
        self.assertEqual(res_ok.output_url, "https://demo.hf.space/out.mp4")


if __name__ == "__main__":
    unittest.main()
