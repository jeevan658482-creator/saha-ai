#!/usr/bin/env python3
"""Derive an update-continuity P-256 signing identity from one protected 256-bit repository secret.
The seed is never printed, stored in source, or included in a build artifact. Fixed certificate
metadata and deterministic ECDSA certificate signing ensure identical DER across releases.
"""
import datetime as dt
import hashlib
import json
import os
import pathlib
import re
import secrets
import subprocess
import sys
import tempfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

ORDER=0xFFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551

def identity(seed: bytes):
    if len(seed)!=32: raise ValueError("Expected a 256-bit private release seed")
    derived=hashlib.sha256(b"Saha AI Android release signing v1\x00"+seed).digest()
    key=ec.derive_private_key(int.from_bytes(derived,"big")%(ORDER-1)+1,ec.SECP256R1())
    name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Saha AI Android Release")])
    pub=key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
    serial=int.from_bytes(hashlib.sha256(pub).digest()[:19],"big") or 1
    cert=(x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
          .serial_number(serial).not_valid_before(dt.datetime(2026,1,1,tzinfo=dt.timezone.utc))
          .not_valid_after(dt.datetime(2056,1,1,tzinfo=dt.timezone.utc))
          .sign(key,hashes.SHA256(),ecdsa_deterministic=True))
    return key,cert

def fingerprint(cert): return cert.fingerprint(hashes.SHA256()).hex()

def selftest():
    # Explicitly synthetic only; no production seed fallback.
    _,a=identity(bytes(range(32)))
    _,b=identity(bytes(range(32)))
    _,c=identity(bytes(range(1,33)))
    assert a.public_bytes(serialization.Encoding.DER)==b.public_bytes(serialization.Encoding.DER)
    assert fingerprint(a)!=fingerprint(c)
    print("Deterministic release certificate test passed.")

def sign(apk, output, signer, version, code):
    raw=os.environ.get("SAHA_RELEASE_SEED","")
    if not re.fullmatch("[a-fA-F0-9]{64}",raw):
        raise SystemExit("Missing valid repository release signing secret")
    key,cert=identity(bytes.fromhex(raw))
    fp=fingerprint(cert)
    # Continuity check: if a release fingerprint was recorded, a different seed cannot silently replace it.
    prior=os.environ.get("SAHA_PRIOR_CERT_SHA256","")
    if prior and prior.lower()!=fp: raise SystemExit("Signing certificate differs from existing release")
    output.mkdir(parents=True,exist_ok=True)
    target=output/"Saha-AI.apk"
    with tempfile.TemporaryDirectory(prefix="saha-sign-") as tmp:
        ks=pathlib.Path(tmp)/"release.p12"
        password=secrets.token_urlsafe(32)
        content=pkcs12.serialize_key_and_certificates(b"saha-release",key,cert,None,serialization.BestAvailableEncryption(password.encode()))
        with os.fdopen(os.open(ks,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600),"wb") as f: f.write(content)
        env=os.environ.copy()
        env.pop("SAHA_RELEASE_SEED",None)
        env["SAHA_TEMP_KS_PASSWORD"]=password
        subprocess.run([signer,"sign","--ks",str(ks),"--ks-type","PKCS12","--ks-key-alias","saha-release",
                        "--ks-pass","env:SAHA_TEMP_KS_PASSWORD","--key-pass","env:SAHA_TEMP_KS_PASSWORD","--out",str(target),str(apk)],env=env,check=True)
        check=subprocess.run([signer,"verify","--verbose","--print-certs",str(target)],env=env,check=True,capture_output=True,text=True)
        if fp not in check.stdout.lower().replace(":",""): raise SystemExit("Unexpected APK certificate")
    manifest={"packageName":"org.saha.ai","versionName":version,"versionCode":int(code),"tag":"v"+version,"sizeBytes":target.stat().st_size,
              "sha256":hashlib.file_digest(target.open("rb"),"sha256").hexdigest(),"signerSha256":fp}
    (output/"saha-update.json").write_text(json.dumps(manifest,indent=2)+"\n")
    print("Signed APK verified; public certificate SHA-256:",fp)

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:selftest()
    elif len(sys.argv)==6:sign(pathlib.Path(sys.argv[1]),pathlib.Path(sys.argv[2]),sys.argv[3],sys.argv[4],sys.argv[5])
    else:raise SystemExit("usage: release_sign.py <unsigned.apk> <out> <apksigner> <version> <code>")
