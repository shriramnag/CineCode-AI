#!/usr/bin/env python3
"""
Lightweight Hugging Face branding updater (ZERO model download, ZERO training).
Reads HF_TOKEN strictly from Kaggle Secrets / Colab Secrets / environment variable.
1. Shriram1/CineCode-AI-3B-GGUF:
   - Server-side rename: Qwen2.5-3B-Instruct.Q4_K_M.gguf -> Shiv-AI-CineCode-3B-Q4_K_M.gguf
   - Update Modelfile (FROM ./Shiv-AI-CineCode-3B-Q4_K_M.gguf)
   - Update README.md (Shiv AI / Shriram Nag Model Card)
2. Shriram1/CineCode-AI-4bit-LoRA:
   - Update README.md (Shiv AI / Shriram Nag Model Card)
"""

from __future__ import annotations

import os
import urllib.request
from pathlib import Path
from huggingface_hub import CommitOperationAdd, CommitOperationCopy, CommitOperationDelete, HfApi

RAW_BASE = "https://raw.githubusercontent.com/shriramnag/CineCode-AI/feature/all-in-one-super-agent/training"
GGUF_REPO = "Shriram1/CineCode-AI-3B-GGUF"
LORA_REPO = "Shriram1/CineCode-AI-4bit-LoRA"
OLD_GGUF = "Qwen2.5-3B-Instruct.Q4_K_M.gguf"
NEW_GGUF = "Shiv-AI-CineCode-3B-Q4_K_M.gguf"


def load_hf_token() -> str:
    try:
        from kaggle_secrets import UserSecretsClient
        tok = UserSecretsClient().get_secret("HF_TOKEN")
        if tok:
            return tok.strip()
    except Exception:
        pass
    try:
        from google.colab import userdata
        tok = userdata.get("HF_TOKEN")
        if tok:
            return tok.strip()
    except Exception:
        pass
    return os.environ.get("HF_TOKEN", "").strip()


def fetch_bytes(filename: str) -> bytes:
    local = Path(__file__).resolve().parent / filename
    if local.exists():
        return local.read_bytes()
    with urllib.request.urlopen(f"{RAW_BASE}/{filename}") as resp:
        return resp.read()


def main() -> None:
    token = load_hf_token()
    assert token, "HF_TOKEN not found in secrets or environment."
    api = HfApi(token=token)

    # 1. Update Shriram1/CineCode-AI-3B-GGUF
    gguf_files = api.list_repo_files(repo_id=GGUF_REPO, repo_type="model")
    ops_gguf = [
        CommitOperationAdd(path_in_repo="Modelfile", path_or_fileobj=fetch_bytes("Modelfile")),
        CommitOperationAdd(path_in_repo="README.md", path_or_fileobj=fetch_bytes("HF_README_3B_GGUF.md")),
    ]
    if OLD_GGUF in gguf_files and NEW_GGUF not in gguf_files:
        ops_gguf.insert(0, CommitOperationCopy(src_path_in_repo=OLD_GGUF, path_in_repo=NEW_GGUF))
        ops_gguf.append(CommitOperationDelete(path_in_repo=OLD_GGUF))
    api.create_commit(
        repo_id=GGUF_REPO,
        repo_type="model",
        operations=ops_gguf,
        commit_message="chore(branding): rename GGUF to Shiv-AI-CineCode-3B-Q4_K_M.gguf, update Modelfile & README",
    )
    print("GGUF_REPO_FILES:", api.list_repo_files(repo_id=GGUF_REPO, repo_type="model"))

    # 2. Update Shriram1/CineCode-AI-4bit-LoRA
    api.create_commit(
        repo_id=LORA_REPO,
        repo_type="model",
        operations=[
            CommitOperationAdd(path_in_repo="README.md", path_or_fileobj=fetch_bytes("HF_README_4BIT_LORA.md")),
        ],
        commit_message="chore(branding): update Model Card README to Shiv AI / Shriram Nag",
    )
    print("LORA_REPO_README_UPDATED: OK")


if __name__ == "__main__":
    main()
