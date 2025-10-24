SECURE BRANCH (Week-11) + Presence
==================================

Build
-----
javac *.java

Run (two terminals)
-------------------
# Terminal 1 (Peer A)
set BIND_ADDR=127.0.0.1
set RSA_BITS=3072
set MAX_FILE_BYTES=26214400
java Main A 7101

# Terminal 2 (Peer B)
set BIND_ADDR=127.0.0.1
set RSA_BITS=3072
set MAX_FILE_BYTES=26214400
java Main B 7201

In B:
/connect A 127.0.0.1 7101
/msg A hello
/peers    (shows friendly peer IDs and last-seen)

Security Notes
--------------
- No hardcoded credentials or secret logging.
- RSA-OAEP + TOFU fingerprint pinning (trust files in ./trust/).
- Framed JSON messages; no Java native deserialization on the wire.
- AES-GCM with AAD binds sender/receiver/type to ciphertext.
- TTL + bounded replay window; file size/type limits.
- Server binds to 127.0.0.1 by default.

Presence
--------
- After HELLO, the remote declares its peerId; sessions are re-keyed to that ID.
- `/peers` shows `peerId`, socket, and `lastSeen` duration.
- Peers are expired if silent for PEER_OFFLINE_MS (default 90s).
