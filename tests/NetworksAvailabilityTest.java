package com.balugaq.jeg.core.managers;

public final class NetworksAvailabilityTest {
    public static final class Ordinary {
        public static boolean isDrawerMaintenanceOnly() { return false; }
    }

    public static final class Maintenance {
        public static boolean isDrawerMaintenanceOnly() { return true; }
    }

    public static final class Broken {
        public static boolean isDrawerMaintenanceOnly() { throw new IllegalStateException(); }
    }

    public static final class Incompatible {
        public static Boolean isDrawerMaintenanceOnly() { return false; }
    }

    public static void main(String[] args) {
        if (!NetworksAvailability.gameplay(Object.class) || !NetworksAvailability.gameplay(Ordinary.class)
                || NetworksAvailability.gameplay(Maintenance.class) || NetworksAvailability.gameplay(Broken.class)
                || NetworksAvailability.gameplay(Incompatible.class)) throw new AssertionError("Unexpected admission");
        if (!NetworksAvailability.hasExpansion(NetworksAvailabilityTest.class.getClassLoader())
                || NetworksAvailability.hasExpansion(ClassLoader.getPlatformClassLoader())
                || Boolean.getBoolean("jeg.test.expansionInitialized")) {
            throw new AssertionError("Optional expansion must be detected without initialization");
        }
    }
}
