package net.stellafield.lumintap;

import java.io.*;
import java.nio.charset.StandardCharsets;

final class ToolboxFiles {
    static final String PREFIX = "lt:block64:";
    static byte[] read(InputStream in, boolean binary) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        for (int n; (n = in.read(chunk)) != -1;) {
            if (buffer.size() + n > 65536) throw new IOException();
            buffer.write(chunk, 0, n);
        }
        byte[] bytes = buffer.toByteArray();
        if (binary) {
            if (bytes.length != 1024) throw new IOException();
            return bytes;
        }
        String text = new String(bytes, StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "");
        if (text.contains("+")) {
            StringBuilder blocks = new StringBuilder();
            int sector = 0;
            for (String line : text.split("\\R")) {
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("+")) {
                    if (!line.equalsIgnoreCase("+Sector " + sector) || blocks.length() != sector * 128)
                        throw new IOException();
                    sector++;
                } else {
                    if (sector == 0 || !line.matches("[0-9a-fA-F]{32}")) throw new IOException();
                    blocks.append(line);
                }
            }
            if (sector != 16) throw new IOException();
            text = blocks.toString();
        }
        text = text.replaceAll("[\\s:]", "");
        if (!text.matches("[0-9A-Fa-f]{2048}")) throw new IOException();
        return ToolboxProtocols.hex(text);
    }

    static boolean binary(String value) {
        return value.startsWith(PREFIX) && value.substring(PREFIX.length()).matches("[0-9A-Fa-f]{128}");
    }

    static String sector(String value) {
        if (binary(value))
            return value.substring(PREFIX.length());
        byte[] data = new byte[64];
        byte[] text = value.getBytes(StandardCharsets.UTF_8);
        if (text.length > 48) throw new IllegalArgumentException();
        System.arraycopy(text, 0, data, 0, text.length);
        System.arraycopy(ToolboxProtocols.hex("FFFFFFFFFFFFFF078069FFFFFFFFFFFF"), 0, data, 48, 16);
        return ToolboxProtocols.hex(data);
    }

    // Text covers the three data blocks. Preserve the entire trailer and embedded zeros.
    static String display(String value) {
        if (!binary(value)) return value;
        byte[] bytes = ToolboxProtocols.hex(sector(value).substring(0, 96));
        int end = bytes.length;
        while (end > 0 && bytes[end - 1] == 0) end--;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < end;) {
            int b = bytes[i] & 255;
            int n = b < 128 ? 1 : b < 224 ? 2 : b < 240 ? 3 : 4;
            String ch = i + n <= end ? new String(bytes, i, n, StandardCharsets.UTF_8) : "";
            if (b < 32 || b == 127 || ch.isEmpty() || ch.contains("\uFFFD")) {
                out.append("\\x").append(ToolboxProtocols.hex(new byte[]{bytes[i++]}));
            } else {
                if (b == '\\') out.append('\\');
                out.append(ch);
                i += n;
            }
        }
        return out.toString();
    }

    static String fromText(String prior, String text) {
        if (!binary(prior)) return text;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < text.length();) {
            if (text.startsWith("\\x", i) && i + 4 <= text.length()
                    && text.substring(i + 2, i + 4).matches("[0-9a-fA-F]{2}")) {
                out.write(Integer.parseInt(text.substring(i + 2, i + 4), 16));
                i += 4;
            } else {
                if (text.startsWith("\\\\", i)) i++;
                int next = i + Character.charCount(text.codePointAt(i));
                byte[] chunk = text.substring(i, next).getBytes(StandardCharsets.UTF_8);
                out.write(chunk, 0, chunk.length);
                i = next;
            }
            if (out.size() > 48) throw new IllegalArgumentException();
        }
        return PREFIX + ToolboxProtocols.hex(java.util.Arrays.copyOf(out.toByteArray(), 48))
                + sector(prior).substring(96);
    }
}
