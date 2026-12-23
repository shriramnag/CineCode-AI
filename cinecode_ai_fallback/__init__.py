"""Plug-and-play 7-tier free AI fallback router & offline Termux suite for CineCode-AI."""

from .api_fallback_router import FallbackRouter, ProviderAttempt, RouterResponse
from .local_ai_client import LocalAiClient, LocalAiResult
from .offline_memory import OfflineMemory
from .offline_video_agent import AutoRamManager, OfflineVideoAgent
from .smart_ai_orchestrator import OrchestratorResponse, SmartAiOrchestrator
from .version_manager import read_version
from .web_browser_agent import WebBrowserAgent, extract_readable_html, parse_voice_command

__all__ = [
    "FallbackRouter",
    "ProviderAttempt",
    "RouterResponse",
    "LocalAiClient",
    "LocalAiResult",
    "OfflineMemory",
    "AutoRamManager",
    "OfflineVideoAgent",
    "OrchestratorResponse",
    "SmartAiOrchestrator",
    "WebBrowserAgent",
    "extract_readable_html",
    "parse_voice_command",
    "read_version",
]
