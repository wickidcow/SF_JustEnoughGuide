package org.bukkit.inventory;

/** Immutable test fixture for the isolated planner. Never included in the plugin JAR. */
public record ItemStack(Type getType, int getAmount, String data) {
    public enum Type { STONE, PICKAXE, LAVA, WATER }

    public int getMaxStackSize() {
        return getType == Type.STONE ? 64 : 1;
    }

    public boolean isSimilar(ItemStack other) {
        return getType == other.getType && data.equals(other.data);
    }

    public ItemStack asQuantity(int amount) {
        return new ItemStack(getType, amount, data);
    }
}
