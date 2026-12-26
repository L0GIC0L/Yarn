#!/usr/bin/env python3
"""Starts a real Audiobookshelf and a real Jellyfin with two short books, for the tests to sign in to.

  servers.py start DIR     makes the books in DIR, starts both servers in Docker and sets them up
  servers.py place NAME    how far "sir" is in Emma, in seconds, by NAME: audiobookshelf or jellyfin
  servers.py stop

Both take the name "sir" and the password "tea and biscuits". Needs docker and ffmpeg.
"""
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

NAME, PASSWORD = "sir", "tea and biscuits"
SHELF, JELLYFIN = "http://127.0.0.1:13378", "http://127.0.0.1:8096"
CLIENT = 'MediaBrowser Client="QA", Device="QA", DeviceId="qa", Version="1"'


def ask(method, url, body=None, **headers):
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(url, data, {"Content-Type": "application/json", **headers}, method=method)
    with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(request, timeout=20) as answer:
        text = answer.read().decode()
    return json.loads(text) if text[:1] in ("{", "[") else text


def until(what, check, seconds=180):
    end = time.time() + seconds
    while time.time() < end:
        try:
            found = check()
            if found:
                print(f"{what}: ready", flush=True)
                return found
        except (OSError, ValueError):
            pass
        time.sleep(1)
    sys.exit(f"{what} did not get ready")


def sound(path, seconds, *more, **tags):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    words = [w for k, v in tags.items() for w in ("-metadata", f"{k}={v}")]
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", f"sine=220:duration={seconds}", *more, *words, "-b:a", "64k", path], check=True)


def books(folder):
    for i, part in enumerate(("Volume One", "Volume Two", "Volume Three"), 1):
        sound(f"{folder}/Jane Austen/Emma/{i:02}.mp3", 60, title=part, album="Emma", artist="Jane Austen", album_artist="Jane Austen", track=i)
    marks = f"{folder}/../chapters.txt"
    with open(marks, "w") as f:
        f.write(";FFMETADATA1\n" + "".join(f"[CHAPTER]\nTIMEBASE=1/1\nSTART={s}\nEND={s + 45}\ntitle={t}\n" for s, t in ((0, "Introduction"), (45, "The Machine"))))
    sound(f"{folder}/H. G. Wells/The Time Machine/The Time Machine.m4b", 90, "-i", marks, "-map_metadata", "1", "-map_chapters", "1", "-f", "mp4", title="The Time Machine", album="The Time Machine", artist="H. G. Wells", album_artist="H. G. Wells")


def shelf_key():
    return {"Authorization": "Bearer " + ask("POST", f"{SHELF}/login", {"username": NAME, "password": PASSWORD})["user"]["accessToken"]}


def jellyfin_key():
    answer = ask("POST", f"{JELLYFIN}/Users/AuthenticateByName", {"Username": NAME, "Pw": PASSWORD}, Authorization=CLIENT)
    return {"Authorization": f'{CLIENT}, Token="{answer["AccessToken"]}"'}


def start(folder):
    folder = os.path.abspath(folder)
    books(f"{folder}/books")
    # An access token of twenty seconds, so that the tests see one run out.
    subprocess.run(["docker", "run", "-d", "--rm", "--name", "qa-audiobookshelf", "-p", "13378:80", "-e", "ACCESS_TOKEN_EXPIRY=20", "-v", f"{folder}/books:/audiobooks:ro", "advplyr/audiobookshelf"], check=True)
    subprocess.run(["docker", "run", "-d", "--rm", "--name", "qa-jellyfin", "-p", "8096:8096", "-v", f"{folder}/books:/media:ro", "jellyfin/jellyfin"], check=True)

    print(until("Audiobookshelf", lambda: ask("GET", f"{SHELF}/status")))
    ask("POST", f"{SHELF}/init", {"newRoot": {"username": NAME, "password": PASSWORD}})
    key = shelf_key()
    library = ask("POST", f"{SHELF}/api/libraries", {"name": "Books", "folders": [{"fullPath": "/audiobooks"}], "mediaType": "book", "provider": "google"}, **key)
    ask("POST", f"{SHELF}/api/libraries/{library['id']}/scan", **key)
    until("Its books", lambda: ask("GET", f"{SHELF}/api/libraries/{library['id']}/items", **shelf_key())["total"] == 2, 60)

    until("Jellyfin", lambda: ask("GET", f"{JELLYFIN}/Startup/User", Authorization=CLIENT))
    ask("POST", f"{JELLYFIN}/Startup/Configuration", {"UICulture": "en-US", "MetadataCountryCode": "US", "PreferredMetadataLanguage": "en"}, Authorization=CLIENT)
    ask("POST", f"{JELLYFIN}/Startup/User", {"Name": NAME, "Password": PASSWORD}, Authorization=CLIENT)
    ask("POST", f"{JELLYFIN}/Startup/Complete", Authorization=CLIENT)
    key = jellyfin_key()
    print(ask("GET", f"{JELLYFIN}/System/Info", **key)["Version"])
    ask("POST", f"{JELLYFIN}/Library/VirtualFolders?" + urllib.parse.urlencode({"name": "Books", "collectionType": "books", "paths": "/media", "refreshLibrary": "false"}), {"LibraryOptions": {}}, **key)
    ask("POST", f"{JELLYFIN}/Library/Refresh", **key)
    until("Its books", lambda: ask("GET", f"{JELLYFIN}/Items?recursive=true&includeItemTypes=AudioBook", **key)["TotalRecordCount"] == 4, 120)


def place(name):
    if name == "audiobookshelf":
        key = shelf_key()
        library = ask("GET", f"{SHELF}/api/libraries", **key)["libraries"][0]["id"]
        emma = next(i for i in ask("GET", f"{SHELF}/api/libraries/{library}/items", **key)["results"] if i["media"]["metadata"]["title"] == "Emma")
        try:
            return ask("GET", f"{SHELF}/api/me/progress/{emma['id']}", **key)["currentTime"]
        except urllib.error.HTTPError:
            return 0
    items = ask("GET", f"{JELLYFIN}/Items?recursive=true&includeItemTypes=AudioBook&sortBy=IndexNumber", **jellyfin_key())["Items"]
    emma = [i["UserData"] for i in items if i.get("Album") == "Emma"]
    return sum(60 if d["Played"] else d["PlaybackPositionTicks"] / 1e7 for d in emma)


if __name__ == "__main__":
    match sys.argv[1:]:
        case ["start", folder]: start(folder)
        case ["place", name]: print(place(name))
        case ["stop"]: subprocess.run(["docker", "stop", "qa-audiobookshelf", "qa-jellyfin"])
        case _: sys.exit(__doc__)
