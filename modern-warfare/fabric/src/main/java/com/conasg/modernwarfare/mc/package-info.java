/**
 * Minecraft-facing gameplay adapters and mod bootstrap code.
 *
 * <p>Shared infrastructure is separated by responsibility: {@code flight} adapts the pure
 * simulation core, {@code network} owns custom payload trust boundaries, {@code radar} owns
 * sensing/IFF support, and {@code wiring} owns physical installation topology.</p>
 */
package com.conasg.modernwarfare.mc;
