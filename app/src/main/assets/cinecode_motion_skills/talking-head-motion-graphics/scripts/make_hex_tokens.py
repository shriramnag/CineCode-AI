"""make_hex_tokens.py <turbo-tokens.txt> <turbo-tokens-hex.txt>
Whisper's token table is "base64(bytes) id". sherpa-onnx decodes token by token, which breaks characters
whose UTF-8 bytes are split across tokens (Hindi, etc.). Re-encode every token as the text "{hex}" so
the recogniser returns "{e0a4}{95}..." and _models.dehex() can join the bytes before decoding."""
import base64, sys
src, dst = sys.argv[1], sys.argv[2]
with open(src) as f, open(dst, "w") as o:
    for line in f:
        b64, idx = line.rsplit(" ", 1)
        raw = base64.b64decode(b64)
        o.write(base64.b64encode(("{" + raw.hex() + "}").encode()).decode() + " " + idx)
print("wrote", dst)
