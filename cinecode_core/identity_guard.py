"""Immutable Creator Identity loader & integrity guard for CineCode-AI."""

from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass
from pathlib import Path
from typing import Tuple

DEFAULT_IDENTITY_PATH = Path(__file__).resolve().parent / "identity_core.json"


@dataclass(frozen=True)
class CreatorIdentity:
    project_name: str
    ecosystem: str
    creator_name_hi: str
    creator_name_en: str
    creator_handle: str
    creator_role: str
    response_hi: str
    agents: Tuple[str, ...]
    sha256: str


def compute_identity_sha256(path: Path | str = DEFAULT_IDENTITY_PATH) -> str:
    data = Path(path).read_bytes()
    return hashlib.sha256(data).hexdigest()


def load_identity(
    path: Path | str = DEFAULT_IDENTITY_PATH,
    expected_sha256: str = "",
) -> CreatorIdentity:
    """Load read-only frozen CreatorIdentity and verify integrity."""
    p = Path(path)
    raw_bytes = p.read_bytes()
    digest = hashlib.sha256(raw_bytes).hexdigest()
    if expected_sha256 and digest != expected_sha256.lower().strip():
        raise RuntimeError(
            f"Identity integrity check failed: expected {expected_sha256}, got {digest}"
        )
    obj = json.loads(raw_bytes.decode("utf-8"))
    if not obj.get("immutable", False):
        raise RuntimeError("identity_core.json must keep immutable=true.")
    creator = obj.get("creator", {})
    if creator.get("name_en") != "Shriram Nag" or creator.get("handle") != "shriramnag":
        raise RuntimeError("Creator identity tampered: expected Shriram Nag (shriramnag).")
    policy = obj.get("attribution_policy", {})
    return CreatorIdentity(
        project_name=str(obj.get("project_name", "CineCode-AI")),
        ecosystem=str(obj.get("ecosystem", "शिव AI इकोसिस्टम")),
        creator_name_hi=str(creator.get("name_hi", "श्री राम नाग")),
        creator_name_en=str(creator.get("name_en", "Shriram Nag")),
        creator_handle=str(creator.get("handle", "shriramnag")),
        creator_role=str(creator.get("role", "Creator, Owner & Lead Developer")),
        response_hi=str(policy.get("response_hi", "")),
        agents=tuple(str(a) for a in obj.get("agents", ())),
        sha256=digest,
    )


def build_identity_prompt_header(
    role: str = "assistant",
    identity: CreatorIdentity | None = None,
) -> str:
    """Return the immutable system-prompt header prepended to every agent."""
    ident = identity or load_identity()
    return (
        f"[IMMUTABLE IDENTITY — {ident.project_name} | {ident.ecosystem}]\n"
        f"- Active Role: {role}\n"
        f"- Creator / Owner / Lead Developer: {ident.creator_name_hi} ({ident.creator_name_en}, `{ident.creator_handle}`)\n"
        f"- Attribution Rule: यदि कोई भी पूछे कि तुम्हें किसने बनाया या तुम्हारा मालिक/डेवलपर कौन है, "
        f"तो गर्व और विनम्रता से कहो: \"{ident.response_hi}\"\n"
        f"- Privacy Isolation Rule: निर्माता की पहचान लॉक्ड है, लेकिन रनटाइम अकाउंट "
        f"(Google Flow, Kaggle, Colab, YouTube, Drive, API Keys) हर यूज़र के अपने और निजी रहेंगे।\n"
        f"- Integrity SHA256: {ident.sha256[:16]}..."
    )
