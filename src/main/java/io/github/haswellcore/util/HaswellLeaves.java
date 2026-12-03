package io.github.haswellcore.util;

import java.util.Arrays;

import net.minecraft.block.Block;
import net.minecraft.world.World;

/**
 * HaswellCore (port of UltramineCore #145): leaf persistence check for BlockLeaves.
 *
 * <p>The vanilla 1.7.10 decay check filled and flood-propagated a 32x32x32 int area on
 * every scheduled leaf tick (729 block lookups plus ~131k array reads), and its distance
 * propagation misbehaved around 2x2 jungle trunks and wide canopies - leaves could decay
 * too early or linger forever. This is a bounded depth-first search over a memoised
 * 16x16x16 window: leaves stay when wood (any block that can sustain leaves) is reachable
 * through air/leaves within {@code searchDistance} steps - the same question vanilla meant
 * to ask, answered correctly and orders of magnitude cheaper. BlockLeaves2 (jungle) inherits
 * the fixed updateTick, so both leaf types are covered.
 *
 * <p>Runs on the server thread only (BlockLeaves.updateTick is guarded by isRemote), so the
 * shared AREA buffer needs no synchronization.
 */
public final class HaswellLeaves
{
    private HaswellLeaves()
    {
    }

    public static boolean canLeavesStay(World world, int blockX, int blockY, int blockZ, int searchDistance)
    {
        return new LeavesPathFinder(world, blockX, blockY, blockZ, searchDistance).canLeavesStay();
    }

    private static final class LeavesPathFinder
    {
        private static final byte SIZE = 16;
        private static final int SIZE_HALF = SIZE / 2;
        private static final byte[] AREA = new byte[SIZE * SIZE * SIZE];
        private static final int EMPTY = 0;
        private static final int WOOD = -1;
        private static final int LEAVES = Byte.MAX_VALUE;
        private static final int WALL = -2;

        private final World world;
        private final int blockX;
        private final int blockY;
        private final int blockZ;
        private final int distance;

        LeavesPathFinder(World world, int blockX, int blockY, int blockZ, int distance)
        {
            this.world = world;
            this.blockX = blockX;
            this.blockY = blockY;
            this.blockZ = blockZ;
            this.distance = distance;
        }

        public boolean canLeavesStay()
        {
            if (distance > 7)
            {
                throw new IllegalArgumentException("distance should be less then 8, given: " + distance);
            }
            if (!world.checkChunksExist(blockX - distance - 1, blockY - distance - 1, blockZ - distance - 1, blockX + distance + 1, blockY + distance + 1, blockZ + distance + 1))
            {
                return true;
            }

            Arrays.fill(AREA, (byte) EMPTY);
            setVal(0, 0, 0, LEAVES);
            return recursivePathFind(0, 0, 0, 0);
        }

        private boolean recursivePathFind(int x, int y, int z, int depth)
        {
            int current = getVal(x, y, z);

            if (current == EMPTY)
            {
                Block block = world.getBlock(blockX + x, blockY + y, blockZ + z);
                current = block.canSustainLeaves(world, blockX + x, blockY + y, blockZ + z) ? WOOD : block.isLeaves(world, blockX + x, blockY + y, blockZ + z) ? LEAVES : WALL;
                setVal(x, y, z, current);
            }

            if (current == WOOD)
            {
                return true;
            }
            else if (current <= depth)
            {
                return false;
            }

            setVal(x, y, z, depth);

            int newDepth = depth + 1;
            if (newDepth > distance)
            {
                return false;
            }

            if (recursivePathFind(x + 1, y, z, newDepth)) return true;
            if (recursivePathFind(x, y + 1, z, newDepth)) return true;
            if (recursivePathFind(x, y, z + 1, newDepth)) return true;
            if (recursivePathFind(x - 1, y, z, newDepth)) return true;
            if (recursivePathFind(x, y - 1, z, newDepth)) return true;
            if (recursivePathFind(x, y, z - 1, newDepth)) return true;
            return false;
        }

        private static int getVal(int x, int y, int z)
        {
            return AREA[((x + SIZE_HALF) << 8) | ((y + SIZE_HALF) << 4) | (z + SIZE_HALF)];
        }

        private static void setVal(int x, int y, int z, int newVal)
        {
            AREA[((x + SIZE_HALF) << 8) | ((y + SIZE_HALF) << 4) | (z + SIZE_HALF)] = (byte) newVal;
        }
    }
}