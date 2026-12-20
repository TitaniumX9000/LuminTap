package net.stellafield.lumintap;

final class ReleaseVersion {
    static int compareVersions(String a, String b) {
        String[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int cmp = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0,
                                      i < y.length ? Integer.parseInt(y[i]) : 0);
            if (cmp != 0) return cmp;
        }
        return 0;
    }

    private static String[] parts(String tag) {
        String v = tag.trim().replaceFirst("^[vV]", "");
        if (!v.matches("\\d+(\\.\\d+){1,3}")) throw new IllegalArgumentException();
        return v.split("\\.");
    }
}
