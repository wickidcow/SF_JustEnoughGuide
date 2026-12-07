package com.balugaq.jeg.utils;

import java.util.Arrays;

/** Runs without Bukkit or external libraries on Java 21. */
public final class MinecraftReleaseVersionTest {
    private static int checks;

    private static void expect(String version, int... expected) {
        int[] actual = MinecraftReleaseVersion.components(version);
        if (!Arrays.equals(actual, expected)) {
            throw new AssertionError(version + ": " + Arrays.toString(actual));
        }
        checks++;
    }

    private static void reject(String version) {
        try {
            MinecraftReleaseVersion.components(version);
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Accepted malformed version: " + version);
    }

    public static void main(String[] args) {
        expect("1.21.11", 1, 21, 11);
        expect("26.2", 26, 2, 0);
        expect("26.3", 26, 3, 0);
        expect("26.4", 26, 4, 0);
        expect("26.4.1", 26, 4, 1);
        expect("26.4 Release Candidate 1", 26, 4, 0);
        expect("26.4-rc-1", 26, 4, 0);
        expect("26.4-rc2", 26, 4, 0);
        expect("26.4 Pre-Release 2", 26, 4, 0);
        expect("26.4-pre-2", 26, 4, 0);
        expect("1.21.2-pre2", 1, 21, 2);
        expect(" 26.4.1 Release Candidate 12 ", 26, 4, 1);
        reject(null);
        reject("");
        reject("26");
        reject("26.4.1.2");
        reject("26.4 Snapshot 1");
        reject("26.4 Release Candidate");
        reject("26.4 Release Candidate 0");
        reject("26.4-rc-0");
        reject("26.4-rc-1-extra");
        reject("26.-4");
        reject("26.4foo");
        reject("26.4.2147483648");
        reject("2147483648.4");
        reject("26.4294967295");
        reject("26w49a");
        System.out.println("Minecraft version parser: " + checks + " checks passed");
    }
}
