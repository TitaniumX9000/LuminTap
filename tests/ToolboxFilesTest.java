package net.stellafield.lumintap;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class ToolboxFilesTest {
    static byte[] read(String value) throws IOException {
        return ToolboxFiles.read(new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8)), false);
    }
    public static void main(String[] args) throws Exception {
        byte[] source = "钥匙 / APDU / NDEF".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        char[] pass = "correct password".toCharArray();
        byte[] sealed = VaultCipher.INSTANCE.transform(source,pass,true);
        if (!java.util.Arrays.equals(source,VaultCipher.INSTANCE.transform(sealed,pass,false))) throw new AssertionError();
        try {
            VaultCipher.INSTANCE.transform(sealed,"wrong password".toCharArray(),false);
            throw new AssertionError();
        } catch (javax.crypto.AEADBadTagException expected) {}
        sealed[sealed.length-1] ^= 1;
        try {
            VaultCipher.INSTANCE.transform(sealed,pass,false);
            throw new AssertionError();
        } catch (javax.crypto.AEADBadTagException expected) {}
        byte[] bytes = new byte[1024];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte)i;
        String hex = ToolboxProtocols.hex(bytes);
        for (int i = 0; i < 16; i++) {
            String raw = ToolboxFiles.PREFIX + hex.substring(i * 128, i * 128 + 128);
            if (!ToolboxFiles.fromText(raw, ToolboxFiles.display(raw)).equals(raw)) throw new AssertionError();
        }
        String[] sectors = new String[16];
        for (int i = 0; i < 16; i++)
            sectors[i] = ToolboxFiles.PREFIX + hex.substring(i * 128, i * 128 + 128);
        for (int format = 0; format < 3; format++) {
            byte[] exported = ToolboxFiles.export(sectors, format);
            byte[] imported = ToolboxFiles.read(new ByteArrayInputStream(exported), format == 0);
            if (!Arrays.equals(bytes, imported)) throw new AssertionError("Format " + format);
        }
        String prior = ToolboxFiles.PREFIX + hex.substring(0, 128);
        String edited = ToolboxFiles.fromText(prior, "你好😀");
        if (!ToolboxFiles.display(edited).equals("你好😀") || !edited.endsWith(hex.substring(96, 128)))
            throw new AssertionError();
        StringBuilder mct = new StringBuilder();
        for (int i = 0; i < 64; i++) {
            if (i % 4 == 0) mct.append("+Sector ").append(i / 4).append('\n');
            mct.append(hex, i * 32, i * 32 + 32).append('\n');
        }
        for (byte[] actual : new byte[][]{read(mct.toString()), read("\uFEFF" + hex),
                ToolboxFiles.read(new ByteArrayInputStream(bytes), true)})
            if (!Arrays.equals(actual, bytes)) throw new AssertionError();
        for (String invalid : new String[]{hex.substring(1), mct.toString().replace("+Sector 9", "+Sector 8")}) {
            try { read(invalid); throw new AssertionError(); } catch (IOException expected) {}
        }
        if (ReleaseVersion.compareVersions("v2.0.0", "2.0.0-preview.1") <= 0 ||
            ReleaseVersion.compareVersions("v2.0.0-preview.10", "2.0.0-preview.2") <= 0 ||
            ReleaseVersion.compareVersions("v2.0.0", "2.0.0-rc.2") <= 0 ||
            ReleaseVersion.compareVersions("v2.0.0-rc.10", "2.0.0-rc.2") <= 0 ||
            ReleaseVersion.compareVersions("2.0.0-rc.1", "2.0.0-preview.2") <= 0 ||
            ReleaseVersion.compareVersions("2.0.0-preview.1", "2.0.0-beta.9") <= 0 ||
            ReleaseVersion.compareVersions("2.0.0-beta.1", "2.0.0-alpha.9") <= 0 ||
            ReleaseVersion.compareVersions("1.7.0", "2.0.0-preview.1") >= 0 ||
            ReleaseVersion.compareVersions("1.7.0", "2.0.0-rc.1") >= 0 ||
            ReleaseVersion.compareVersions("v1.10.0", "1.9.9") <= 0 ||
            ReleaseVersion.compareVersions("1.4", "v1.4.0") != 0) throw new AssertionError();
        for (String bad : new String[]{"2.0.0-foo.1", "2.0.0-rc.0", "2.0.0-rc"}) {
            try {
                ReleaseVersion.compareVersions("v2.0.0", bad);
                throw new AssertionError("Expected rejection: " + bad);
            } catch (IllegalArgumentException expected) {}
        }
        System.out.println("Import and version checks passed");
    }
}
