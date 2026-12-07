package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.projectile.AbstractArrow
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.item.AxeItem
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.joml.Vector3d
import org.valkyrienskies.mod.common.toWorldCoordinates
import org.valkyrienskies.mod.common.util.toJOML

internal class SpiderImpact(val impulse: Vector3d, val point: Vector3d) {
    companion object {
        fun from(level: Level, source: DamageSource, damage: Float, point: Vec3): SpiderImpact? {
            if (source.`is`(DamageTypeTags.IS_EXPLOSION)) return null
            val direct = source.directEntity
            val origin = source.sourcePosition?.let { level.toWorldCoordinates(it) }
            var direction = origin?.let(point::subtract) ?: Vec3.ZERO
            var strength = 0.65 + 0.12 * damage
            if (direct is LivingEntity) {
                direction = direction.multiply(1.0, 0.0, 1.0)
                if (direction.lengthSqr() < 1e-8) direction = direct.lookAngle.multiply(1.0, 0.0, 1.0)
                direction = direction.normalize().add(0.0, 0.23, 0.0)
                strength += direct.getAttribute(Attributes.ATTACK_KNOCKBACK)?.value ?: 0.0
                strength += 0.95 * EnchantmentHelper.getKnockbackBonus(direct)
                if (direct.isSprinting) strength += 1.0
                if (direct.mainHandItem.item is AxeItem) strength += 0.45
            } else if (direct != null && (direct is Projectile || source.`is`(DamageTypeTags.IS_PROJECTILE))) {
                if (direct.deltaMovement.lengthSqr() > 1e-8) direction = direct.deltaMovement
                strength += when (direct) {
                    is PotatoProjectileEntity -> direct.projectileType?.knockback()?.toDouble() ?: 0.0
                    is AbstractArrow -> direct.knockback.toDouble()
                    else -> 0.0
                }
            }
            val impulse = direction.toJOML()
            if (!impulse.isFinite || impulse.lengthSquared() < 1e-8 || !strength.isFinite()) return null
            return SpiderImpact(impulse.normalize(1000.0 * strength.coerceIn(0.0, 6.0)), point.toJOML())
        }
    }
}
