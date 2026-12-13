package com.custom.tvshortcutstudio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class ApkBuilder {

    public static void buildAndSignApk(
            InputStream templateApkStream,
            InputStream pk8Stream,
            InputStream certDerStream,
            String newPackageName,
            String newAppLabel,
            int versionCode,
            String shortcutJson,
            byte[] iconPng,
            byte[] bannerPng,
            File outApkFile
    ) throws Exception {
        // 1. Read all entries from template APK
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(templateApkStream)) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if (ze.isDirectory()) continue;
                String name = ze.getName();
                if (name.startsWith("META-INF/")) continue;
                entries.put(name, readAll(zis));
            }
        }

        // 2. Patch AndroidManifest.xml (UTF-16LE AXML string pool + versionCode)
        byte[] origManifest = entries.get("AndroidManifest.xml");
        if (origManifest == null) throw new IllegalStateException("Missing AndroidManifest.xml in template");
        Map<String, String> replacements = new LinkedHashMap<>();
        replacements.put("com.tvsc.template00000", newPackageName);
        replacements.put("TVSHORTCUT_LABEL_PLACEHOLDER", newAppLabel);
        byte[] patchedManifest = patchAxmlStrings(origManifest, replacements);
        patchInt32LE(patchedManifest, 135792468, Math.max(1, versionCode));
        entries.put("AndroidManifest.xml", patchedManifest);

        // 3. Replace shortcut.json, icon, and banner
        entries.put("assets/shortcut.json", shortcutJson.getBytes(StandardCharsets.UTF_8));
        if (iconPng != null) entries.put("res/drawable/ic_launcher.png", iconPng);
        if (bannerPng != null) entries.put("res/drawable/tv_banner.png", bannerPng);

        // 4. Load raw PKCS#8 private key & X.509 DER certificate (works on all Android versions)
        byte[] pk8Bytes = readAll(pk8Stream);
        PrivateKey privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pk8Bytes));
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(certDerStream);

        // 5. Build MANIFEST.MF and CERT.SF (JAR v1 signing with SHA-256)
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        StringBuilder mf = new StringBuilder();
        mf.append("Manifest-Version: 1.0\r\nCreated-By: TV Shortcut Studio\r\n\r\n");

        Map<String, String> entrySectionDigests = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String digestB64 = b64(sha256.digest(e.getValue()));
            String section = "Name: " + e.getKey() + "\r\nSHA-256-Digest: " + digestB64 + "\r\n\r\n";
            mf.append(section);
            entrySectionDigests.put(e.getKey(), b64(sha256.digest(section.getBytes(StandardCharsets.UTF_8))));
        }
        byte[] mfBytes = mf.toString().getBytes(StandardCharsets.UTF_8);

        StringBuilder sf = new StringBuilder();
        sf.append("Signature-Version: 1.0\r\nCreated-By: TV Shortcut Studio\r\n");
        sf.append("SHA-256-Digest-Manifest: ").append(b64(sha256.digest(mfBytes))).append("\r\n\r\n");
        for (Map.Entry<String, String> e : entrySectionDigests.entrySet()) {
            sf.append("Name: ").append(e.getKey()).append("\r\n");
            sf.append("SHA-256-Digest: ").append(e.getValue()).append("\r\n\r\n");
        }
        byte[] sfBytes = sf.toString().getBytes(StandardCharsets.UTF_8);

        // 6. Sign CERT.SF -> PKCS#7 SignedData DER (META-INF/CERT.RSA)
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(privateKey);
        sig.update(sfBytes);
        byte[] sigBytes = sig.sign();
        byte[] pkcs7 = buildPkcs7SignedData(cert, sigBytes);

        // 7. Write final signed APK
        if (outApkFile.getParentFile() != null) outApkFile.getParentFile().mkdirs();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outApkFile))) {
            zos.setLevel(6);
            writeZipEntry(zos, "META-INF/MANIFEST.MF", mfBytes);
            writeZipEntry(zos, "META-INF/CERT.SF", sfBytes);
            writeZipEntry(zos, "META-INF/CERT.RSA", pkcs7);
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                writeZipEntry(zos, e.getKey(), e.getValue());
            }
        }
    }

    private static void writeZipEntry(ZipOutputStream zos, String name, byte[] data) throws Exception {
        ZipEntry ze = new ZipEntry(name);
        zos.putNextEntry(ze);
        zos.write(data);
        zos.closeEntry();
    }

    private static byte[] readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private static String b64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static void patchInt32LE(byte[] data, int target, int replacement) {
        byte t0 = (byte) (target & 0xFF);
        byte t1 = (byte) ((target >> 8) & 0xFF);
        byte t2 = (byte) ((target >> 16) & 0xFF);
        byte t3 = (byte) ((target >> 24) & 0xFF);
        byte r0 = (byte) (replacement & 0xFF);
        byte r1 = (byte) ((replacement >> 8) & 0xFF);
        byte r2 = (byte) ((replacement >> 16) & 0xFF);
        byte r3 = (byte) ((replacement >> 24) & 0xFF);
        for (int i = 0; i <= data.length - 4; i++) {
            if (data[i] == t0 && data[i + 1] == t1 && data[i + 2] == t2 && data[i + 3] == t3) {
                data[i] = r0;
                data[i + 1] = r1;
                data[i + 2] = r2;
                data[i + 3] = r3;
            }
        }
    }

    // --- Binary AXML UTF-16LE String Pool Patcher ---
    static byte[] patchAxmlStrings(byte[] axml, Map<String, String> replacements) throws Exception {
        ByteBuffer bb = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN);
        int fileType = bb.getShort(0) & 0xFFFF;
        int fileHdrSize = bb.getShort(2) & 0xFFFF;
        int fileSize = bb.getInt(4);
        if (fileType != 0x0003) throw new IllegalArgumentException("Not AXML");

        int spOffset = fileHdrSize; // usually 8
        int spType = bb.getShort(spOffset) & 0xFFFF;
        int spHdrSize = bb.getShort(spOffset + 2) & 0xFFFF;
        int spSize = bb.getInt(spOffset + 4);
        int strCount = bb.getInt(spOffset + 8);
        int styleCount = bb.getInt(spOffset + 12);
        int flags = bb.getInt(spOffset + 16);
        int stringsStart = bb.getInt(spOffset + 20);
        int stylesStart = bb.getInt(spOffset + 24);
        if (spType != 0x0001 || (flags & 0x100) != 0 || styleCount != 0) {
            throw new IllegalArgumentException("Unsupported AXML string pool format");
        }

        // Read existing UTF-16LE strings
        List<String> strings = new ArrayList<>(strCount);
        int offsetsBase = spOffset + spHdrSize;
        int dataBase = spOffset + stringsStart;
        for (int i = 0; i < strCount; i++) {
            int rel = bb.getInt(offsetsBase + i * 4);
            int pos = dataBase + rel;
            int len = bb.getShort(pos) & 0xFFFF;
            pos += 2;
            if ((len & 0x8000) != 0) {
                len = ((len & 0x7FFF) << 16) | (bb.getShort(pos) & 0xFFFF);
                pos += 2;
            }
            String s = new String(axml, pos, len * 2, StandardCharsets.UTF_16LE);
            if (replacements.containsKey(s)) {
                s = replacements.get(s);
            }
            strings.add(s);
        }

        // Rebuild UTF-16LE string data
        ByteArrayOutputStream strData = new ByteArrayOutputStream();
        int[] newOffsets = new int[strCount];
        for (int i = 0; i < strCount; i++) {
            newOffsets[i] = strData.size();
            String s = strings.get(i);
            int len = s.length();
            if (len > 0x7FFF) throw new IllegalArgumentException("String too long");
            strData.write(len & 0xFF);
            strData.write((len >> 8) & 0xFF);
            strData.write(s.getBytes(StandardCharsets.UTF_16LE));
            strData.write(0);
            strData.write(0);
        }
        while (strData.size() % 4 != 0) strData.write(0);

        byte[] newStrData = strData.toByteArray();
        int newSpSize = spHdrSize + strCount * 4 + newStrData.length;
        int restOffset = spOffset + spSize;
        int restLen = fileSize - restOffset;
        int newFileSize = fileHdrSize + newSpSize + restLen;

        ByteBuffer out = ByteBuffer.allocate(newFileSize).order(ByteOrder.LITTLE_ENDIAN);
        // File header
        out.putShort((short) fileType);
        out.putShort((short) fileHdrSize);
        out.putInt(newFileSize);
        // String pool header
        out.putShort((short) spType);
        out.putShort((short) spHdrSize);
        out.putInt(newSpSize);
        out.putInt(strCount);
        out.putInt(0); // styleCount
        out.putInt(flags);
        out.putInt(spHdrSize + strCount * 4); // stringsStart
        out.putInt(stylesStart);
        for (int off : newOffsets) out.putInt(off);
        out.put(newStrData);
        // Remaining AXML chunks
        out.put(axml, restOffset, restLen);
        return out.array();
    }

    // --- Minimal Pure-Java DER / PKCS#7 SignedData Builder (SHA256withRSA) ---
    private static byte[] buildPkcs7SignedData(X509Certificate cert, byte[] signatureBytes) throws Exception {
        byte[] oidSignedData = derOid("1.2.840.113549.1.7.2");
        byte[] oidData = derOid("1.2.840.113549.1.7.1");
        byte[] oidSha256 = derOid("2.16.840.1.101.3.4.2.1");
        byte[] oidRsaEnc = derOid("1.2.840.113549.1.1.1");

        byte[] algSha256 = derSeq(oidSha256, new byte[]{0x05, 0x00});
        byte[] algRsa = derSeq(oidRsaEnc, new byte[]{0x05, 0x00});
        byte[] digestAlgs = derSet(algSha256);
        byte[] encapContentInfo = derSeq(oidData);
        byte[] certsCtx = derTag(0xA0, cert.getEncoded());

        byte[] issuerAndSerial = derSeq(
                cert.getIssuerX500Principal().getEncoded(),
                derInt(cert.getSerialNumber())
        );
        byte[] signerInfo = derSeq(
                derInt(BigInteger.ONE),
                issuerAndSerial,
                algSha256,
                algRsa,
                derOctetString(signatureBytes)
        );
        byte[] signerInfos = derSet(signerInfo);

        byte[] signedData = derSeq(
                derInt(BigInteger.ONE),
                digestAlgs,
                encapContentInfo,
                certsCtx,
                signerInfos
        );
        return derSeq(oidSignedData, derTag(0xA0, signedData));
    }

    private static byte[] derTag(int tag, byte[] content) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write(tag);
        int len = content.length;
        if (len < 128) {
            bos.write(len);
        } else if (len < 256) {
            bos.write(0x81);
            bos.write(len);
        } else if (len < 65536) {
            bos.write(0x82);
            bos.write((len >> 8) & 0xFF);
            bos.write(len & 0xFF);
        } else {
            bos.write(0x83);
            bos.write((len >> 16) & 0xFF);
            bos.write((len >> 8) & 0xFF);
            bos.write(len & 0xFF);
        }
        bos.write(content, 0, content.length);
        return bos.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (byte[] p : parts) bos.write(p, 0, p.length);
        return bos.toByteArray();
    }

    private static byte[] derSeq(byte[]... parts) { return derTag(0x30, concat(parts)); }
    private static byte[] derSet(byte[]... parts) { return derTag(0x31, concat(parts)); }
    private static byte[] derInt(BigInteger v) { return derTag(0x02, v.toByteArray()); }
    private static byte[] derOctetString(byte[] b) { return derTag(0x04, b); }

    private static byte[] derOid(String oid) {
        String[] parts = oid.split("\\.");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write(Integer.parseInt(parts[0]) * 40 + Integer.parseInt(parts[1]));
        for (int i = 2; i < parts.length; i++) {
            long val = Long.parseLong(parts[i]);
            byte[] tmp = new byte[10];
            int idx = 0;
            tmp[idx++] = (byte) (val & 0x7F);
            val >>= 7;
            while (val > 0) {
                tmp[idx++] = (byte) ((val & 0x7F) | 0x80);
                val >>= 7;
            }
            for (int j = idx - 1; j >= 0; j--) bos.write(tmp[j]);
        }
        return derTag(0x06, bos.toByteArray());
    }
}
