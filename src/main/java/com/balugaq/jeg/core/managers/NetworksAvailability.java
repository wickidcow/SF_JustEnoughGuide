/*
 * Copyright (c) 2024-2026 balugaq
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.balugaq.jeg.core.managers;

import java.lang.reflect.Modifier;

/** A maintenance-only Networks plugin is enabled but must not load gameplay classes. */
final class NetworksAvailability {
    private NetworksAvailability() {}

    static boolean gameplay(Class<?> owner) {
        try {
            var method = owner.getMethod("isDrawerMaintenanceOnly");
            return Modifier.isStatic(method.getModifiers()) && method.getReturnType() == boolean.class
                    && Boolean.FALSE.equals(method.invoke(null));
        } catch (NoSuchMethodException legacy) {
            // Older Networks distributions have no maintenance-only startup mode.
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static boolean hasExpansion(ClassLoader loader) {
        try {
            Class.forName("com.ytdd9527.networksexpansion.implementation.ExpansionItems", false, loader);
            return true;
        } catch (ClassNotFoundException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }
}
