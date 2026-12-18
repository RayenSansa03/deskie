"""The Project tab: the state of one configured git repository, a safe pull, and grouped launches."""
import asyncio
import json
import subprocess

import pytest

from desk_server.config import ConfigError, load_catalog, load_project
from desk_server.executor import ActionExecutor
from desk_server.gitrepo import GitProject
from desk_server.protocol import make
from fakes import FakeBackend
from test_app import hello
from test_stream import build

PROJECT = """
project:
  name: demo
  path: '{path}'
  actions:
    - {{id: proj_hub, label: GitHub, icon: github, category: project, type: open, path: 'https://github.com'}}
    - {{id: proj_colab, label: Colab, icon: colab, category: project, type: open, path: 'https://colab.research.google.com'}}
    - {{id: proj_all, label: Code mode, icon: play, category: project, type: group, actions: [proj_hub, proj_colab]}}
"""


def git(cwd, *args):
    subprocess.run(
        ["git", "-c", "user.name=t", "-c", "user.email=t@example.invalid", *args],
        cwd=cwd, check=True, capture_output=True,
    )


def repo(tmp_path):
    path = tmp_path / "repo"
    path.mkdir()
    git(path, "init", "-q", "-b", "main")
    (path / "a.txt").write_text("1", encoding="utf-8")
    git(path, "add", ".")
    git(path, "commit", "-qm", "first")
    return path


def config(tmp_path, path):
    cfg = tmp_path / "project.yaml"
    cfg.write_text("actions: []\n" + PROJECT.format(path=path), encoding="utf-8")
    return cfg


def test_status_reports_branch_changes_and_last_commit(tmp_path):
    path = repo(tmp_path)
    (path / "b.txt").write_text("2", encoding="utf-8")
    status = GitProject(path).status()
    assert status["branch"] == "main"
    assert status["changed"] == 1
    assert status["lastSubject"] == "first"
    assert status["ahead"] is None and status["behind"] is None


def test_pull_only_fast_forwards_from_the_tracked_remote(tmp_path):
    origin = repo(tmp_path)
    assert GitProject(origin).pull() == "no_remote"
    git(tmp_path, "clone", "-q", str(origin), "clone")
    clone = GitProject(tmp_path / "clone")
    assert clone.pull() == "up_to_date"
    (origin / "a.txt").write_text("2", encoding="utf-8")
    git(origin, "commit", "-qam", "second")
    assert clone.pull() == "updated"
    assert clone.status()["lastSubject"] == "second"


def test_a_folder_that_is_not_a_repository_has_no_status(tmp_path):
    assert GitProject(tmp_path / "missing").status() is None


def test_code_mode_runs_every_action_of_the_group(tmp_path):
    catalog = load_catalog(config(tmp_path, tmp_path), tmp_path)
    backend = FakeBackend()
    result = asyncio.run(ActionExecutor(catalog, backend, tmp_path).run("proj_all"))
    assert result.ok
    assert [c[0] for c in backend.calls] == ["open_path", "open_path"]


def test_a_group_may_only_name_known_plain_actions(tmp_path):
    cfg = tmp_path / "bad.yaml"
    cfg.write_text(
        "actions:\n  - {id: g, label: G, icon: app, category: a, type: group, actions: [nope]}\n",
        encoding="utf-8",
    )
    with pytest.raises(ConfigError):
        load_catalog(cfg, tmp_path)


def test_subscriber_gets_the_project_and_can_pull(tmp_path):
    path = repo(tmp_path)
    client, new_token = build(
        tmp_path, project=load_project(config(tmp_path, path)), git=GitProject(path), context_interval_s=0.02,
    )
    with client.websocket_connect("/ws") as ws:
        ws.send_text(hello(new_token()))
        ws.receive_text()
        ws.receive_text()
        ws.send_text(make("project.subscribe"))
        update = json.loads(ws.receive_text())
        assert update["type"] == "project.update"
        assert update["payload"]["name"] == "demo"
        assert update["payload"]["branch"] == "main"
        assert [a["id"] for a in update["payload"]["actions"]] == ["proj_hub", "proj_colab", "proj_all"]
        assert "path" not in json.dumps(update["payload"])
        ws.send_text(make("project.pull", id="p1"))
        result = json.loads(ws.receive_text())
        assert (result["type"], result["id"], result["payload"]) == ("project.pull.result", "p1", {"result": "no_remote"})
