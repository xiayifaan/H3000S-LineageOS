# -*- coding: utf-8 -*-
"""电量角标 构建（aapt2 + javac + d8 + apksig，v1+v2 签名）"""
import os
import shutil
import subprocess
import sys
import zipfile

PROJ = r"D:\Deepseek\work\apk\toolbox"
LIBS = os.path.join(PROJ, "libs")
SETJUMP = r"D:\Deepseek\work\apk\setjump"
SDK = r"D:\Deepseek\tools\sdk"
AAPT2 = os.path.join(SDK, "aapt2", "aapt2.exe")
ANDROID_JAR = os.path.join(SDK, "plat26", "android-8.0.0", "android.jar")
R8 = os.path.join(SDK, "r8.jar")
APKSIG = os.path.join(SDK, "apksig.jar")
JDK = os.path.join(SDK, "jdk", "jdk-17.0.21.1+2", "bin")
JAVAC = os.path.join(JDK, "javac.exe")
JAVA = os.path.join(JDK, "java.exe")
KEYTOOL = os.path.join(JDK, "keytool.exe")

BUILD = os.path.join(PROJ, "build")
GEN = os.path.join(BUILD, "gen")
CLASSES = os.path.join(BUILD, "classes")
DEX = os.path.join(BUILD, "dex")
KS = os.path.join(SETJUMP, "build", "testkey.jks")


def run(args, **kw):
    print("+", " ".join(args))
    r = subprocess.run(args, capture_output=True, text=True, **kw)
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit("FAILED: %s" % args[0])
    if r.stdout.strip():
        print(r.stdout.strip()[:2000])
    return r


def main():
    for d in (GEN, CLASSES, DEX):
        shutil.rmtree(d, ignore_errors=True)
        os.makedirs(d, exist_ok=True)

    res_zip = os.path.join(BUILD, "res.zip")
    if os.path.exists(res_zip):
        os.remove(res_zip)
    run([AAPT2, "compile", "--dir", os.path.join(PROJ, "res"), "-o", res_zip])

    base = os.path.join(BUILD, "base.apk")
    if os.path.exists(base):
        os.remove(base)
    run([AAPT2, "link", "-o", base, "-I", ANDROID_JAR,
         "--manifest", os.path.join(PROJ, "AndroidManifest.xml"),
         "-R", res_zip, "--java", GEN, "--auto-add-overlay",
         "--min-sdk-version", "21", "--target-sdk-version", "26"])

    srcs = [os.path.join(GEN, "com", "tb", "toolbox", "R.java")]
    for n in ("Ui", "Col", "Gpu", "CpuAct", "HardwareAct", "TestAct", "HomeAct", "SettingsAct", "BattAct", "PermAct", "BattOverlay", "BootReceiver", "Starter", "ToolAct", "ShellRunner", "ShizukuShell", "PowerMenuService"):
        srcs.append(os.path.join(PROJ, "src", "com", "tb", "toolbox", n + ".java"))
    lib_jars = [os.path.join(LIBS, "api", "classes.jar"),
                os.path.join(LIBS, "provider", "classes.jar"),
                os.path.join(LIBS, "aidl", "classes.jar"),
                os.path.join(LIBS, "shared", "classes.jar")]
    lib_cp = os.pathsep.join(lib_jars)
    run([JAVAC, "-encoding", "UTF-8", "-source", "8", "-target", "8",
         "-bootclasspath", ANDROID_JAR, "-cp", lib_cp, "-d", CLASSES] + srcs)

    classes = []
    for root, _dirs, files in os.walk(CLASSES):
        for f in files:
            if f.endswith(".class"):
                classes.append(os.path.join(root, f))
    # Shizuku 的类要一起进 dex（provider 里的 ShizukuProvider 由系统实例化）
    run([JAVA, "-cp", R8, "com.android.tools.r8.D8", "--min-api", "21",
         "--lib", ANDROID_JAR, "--output", DEX] + classes + lib_jars)

    dex = os.path.join(DEX, "classes.dex")
    unaligned = os.path.join(BUILD, "unaligned.apk")
    with zipfile.ZipFile(base) as zin, zipfile.ZipFile(unaligned, "w", zipfile.ZIP_DEFLATED) as zout:
        for it in zin.infolist():
            zout.writestr(it, zin.read(it.filename))
        zout.write(dex, "classes.dex")

    if not os.path.exists(KS):
        run([KEYTOOL, "-genkeypair", "-keystore", KS, "-alias", "testkey",
             "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-storepass", "android", "-keypass", "android",
             "-dname", "CN=Test,O=Test,C=CN",
             "-sigalg", "SHA1withRSA", "-digestalg", "SHA1"])

    signer_dir = os.path.join(BUILD, "signer")
    os.makedirs(signer_dir, exist_ok=True)
    run([JAVAC, "-encoding", "UTF-8", "-cp", APKSIG,
         "-d", signer_dir, os.path.join(SETJUMP, "ApkSign2.java")])

    signed = os.path.join(BUILD, "signed.apk")
    if os.path.exists(signed):
        os.remove(signed)
    run([JAVA, "-cp", APKSIG + os.pathsep + signer_dir, "ApkSign2",
         unaligned, signed, KS, "android", "testkey"])
    print("OK", signed, os.path.getsize(signed))


if __name__ == "__main__":
    main()
