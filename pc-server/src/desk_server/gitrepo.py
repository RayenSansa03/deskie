"""One configured git repository: read its state, or fast-forward it. Nothing else is ever run."""
from __future__ import annotations

import os
import subprocess
from pathlib import Path

TIMEOUT_S = 30


class GitProject:
    def __init__(self, path: Path) -> None:
        self._path = Path(path)

    def _git(self, *args: str) -> str | None:
        """Output of one fixed git command, or None when it fails. Never prompts for a password."""
        try:
            done = subprocess.run(
                ["git", "-C", str(self._path), *args],
                capture_output=True, encoding="utf-8", errors="replace", timeout=TIMEOUT_S,
                env={**os.environ, "GIT_TERMINAL_PROMPT": "0", "GCM_INTERACTIVE": "never"},
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
        except (OSError, subprocess.TimeoutExpired):
            return None
        return done.stdout if done.returncode == 0 else None

    def status(self) -> dict | None:
        text = self._git("--no-optional-locks", "status", "--porcelain=v2", "--branch")
        if text is None:
            return None
        branch, ahead, behind, changed = "", None, None, 0
        for line in text.splitlines():
            if line.startswith("# branch.head "):
                branch = line.removeprefix("# branch.head ")
            elif line.startswith("# branch.ab "):
                plus, minus = line.removeprefix("# branch.ab ").split()
                ahead, behind = int(plus), -int(minus)
            elif not line.startswith("#"):
                changed += 1
        last = (self._git("log", "-1", "--format=%ct%n%s") or "").splitlines()
        return {
            "branch": branch, "changed": changed, "ahead": ahead, "behind": behind,
            "lastCommitAt": int(last[0]) if last else None,
            "lastSubject": last[1][:120] if len(last) > 1 else None,
        }

    def pull(self) -> str:
        """`updated`, `up_to_date`, `no_remote` or `failed` (diverged, offline, or login needed)."""
        if self._git("rev-parse", "--abbrev-ref", "@{upstream}") is None:
            return "no_remote"
        before = self._git("rev-parse", "HEAD")
        if self._git("pull", "--ff-only") is None:
            return "failed"
        return "up_to_date" if self._git("rev-parse", "HEAD") == before else "updated"
