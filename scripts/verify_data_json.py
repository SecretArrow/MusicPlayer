#!/usr/bin/env python3
"""Simulates the hand-written Kotlin JSON in LibraryRepository/PlaylistRepository
to prove the emitted JSON is valid and round-trips through org.json semantics
(Python's json is equivalent for these constructs)."""

import json


def escape_json(value: str) -> str:
    # Mirrors the Kotlin escapeJson: \\, \", \n, \r, \t, \b, \f, \u00xx
    out = []
    for c in value:
        if c == '\\':
            out.append('\\\\')
        elif c == '"':
            out.append('\\"')
        elif c == '\n':
            out.append('\\n')
        elif c == '\r':
            out.append('\\r')
        elif c == '\t':
            out.append('\\t')
        elif c == '\b':
            out.append('\\b')
        elif c == '\f':
            out.append('\\f')
        elif ord(c) < 0x20:
            out.append('\\u%04x' % ord(c))
        else:
            out.append(c)
    return ''.join(out)


def write_track(t) -> str:
    # Field order and quoting identical to Kotlin writeTrack
    s = '{"id":"' + escape_json(t['id'])
    s += '","title":"' + escape_json(t['title'])
    s += '","artist":"' + escape_json(t['artist'])
    s += '","album":"' + escape_json(t['album'])
    s += '","genre":"' + escape_json(t['genre'])
    s += '","year":%d' % t['year']
    s += ',"durationSecs":%d' % t['durationSecs']
    s += ',"cover":[' + ','.join(
        '["' + escape_json(a) + '","' + escape_json(b) + '"]' for a, b in t['cover']
    ) + ']'
    s += ',"uri":"' + escape_json(t['uri'])
    s += '","hasArtwork":' + ('true' if t['hasArtwork'] else 'false')
    s += ',"trackNumber":%d' % t['trackNumber']
    s += ',"bitrateKbps":%d' % t['bitrateKbps']
    s += ',"sampleRate":%d' % t['sampleRate']
    s += ',"addedAtSecs":%d' % t['addedAtSecs']
    return s + '}'


def write_playlist(p) -> str:
    s = '{"id":"' + escape_json(p['id'])
    s += '","title":"' + escape_json(p['title'])
    s += '","description":"' + escape_json(p['description'])
    s += '","trackIds":[' + ','.join('"' + escape_json(i) + '"' for i in p['trackIds']) + ']'
    s += ',"coverStart":"' + escape_json(p['cover'][0])
    s += '","coverEnd":"' + escape_json(p['cover'][1])
    s += '","createdBy":"' + escape_json(p['createdBy'])
    s += '","createdAt":%d' % p['createdAt']
    s += ',"updatedAt":%d' % p['updatedAt']
    return s + '}'


# --- Library round-trip -----------------------------------------------------
track = {
    'id': '42', 'title': 'Song "quoted"\ttab\nnewline \\ back',
    'artist': 'Unknown artist', 'album': 'Unknown album', 'genre': 'Music',
    'year': 2021, 'durationSecs': 215,
    'cover': [('#6366f1', '#8b5cf6'), ('#8b5cf6', '#d946ef')],
    'uri': 'content://media/external/audio/media/42',
    'hasArtwork': True, 'trackNumber': 3, 'bitrateKbps': 320,
    'sampleRate': 44100, 'addedAtSecs': 1700000000,
}
json_lib = '[' + write_track(track) + ']'
parsed = json.loads(json_lib)
assert parsed[0]['title'] == track['title'], parsed[0]['title']
assert [tuple(c) for c in parsed[0]['cover']] == track['cover']
assert parsed[0]['uri'] == track['uri']
assert parsed[0]['addedAtSecs'] == track['addedAtSecs']
print('library JSON valid, round-trip OK')
print(json_lib[:140] + '...')

# --- Playlist round-trip ---------------------------------------------------
playlist = {
    'id': 'uuid-1234', 'title': 'New Playlist', 'description': 'desc "x"',
    'trackIds': ['42', '43'], 'cover': ('#6366f1', '#8b5cf6'),
    'createdBy': 'You', 'createdAt': 1700000000123, 'updatedAt': 1700000000123,
}
json_pl = '[' + write_playlist(playlist) + ']'
parsed_pl = json.loads(json_pl)
assert parsed_pl[0]['title'] == playlist['title']
assert parsed_pl[0]['trackIds'] == playlist['trackIds']
assert parsed_pl[0]['coverStart'] == playlist['cover'][0]
print('playlist JSON valid, round-trip OK')

# --- Control chars beyond the escape table ---------------------------------
weird = {'id': '7', 'title': '\x01\x02ctl', 'artist': 'a', 'album': 'b',
         'genre': 'g', 'year': 0, 'durationSecs': 0, 'cover': [('#1', '#2')],
         'uri': '', 'hasArtwork': False, 'trackNumber': 0,
         'bitrateKbps': 0, 'sampleRate': 0, 'addedAtSecs': 0}
w = json.loads('[' + write_track(weird) + ']')
assert w[0]['title'] == weird['title']
print('control-char escape OK')
print('ALL JSON CHECKS PASSED')
