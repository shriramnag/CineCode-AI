"""Plug-and-play 7-tier free AI fallback router & Termux offline LLM module for CineCode-AI."""

from .api_fallback_router import FallbackRouter, ProviderAttempt, RouterResponse
from .local_ai_client import LocalAiClient, LocalAiResult
from .version_manager import read_version

__all__ = [
    "FallbackRouter",
    "ProviderAttempt",
    "RouterResponse",
    "LocalAiClient",
    "LocalAiResult",
    "read_version",
]
