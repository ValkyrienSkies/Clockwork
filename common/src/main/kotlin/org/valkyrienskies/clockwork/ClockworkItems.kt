package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderSpawnEggItem
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrItem
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrItemRenderer
import org.valkyrienskies.clockwork.content.physicalities.wheel.AirPumpItem
import org.valkyrienskies.clockwork.content.physicalities.wheel.AirPumpRenderer
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelItem
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelSize
import org.valkyrienskies.clockwork.content.physicalities.wheel.TireItem
import org.valkyrienskies.clockwork.content.physicalities.wheel.TireType
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelItemRenderer

import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintItem
import org.valkyrienskies.clockwork.content.schematics.EmptyBlueprintItem
import org.valkyrienskies.clockwork.content.curiosities.strut.StrutItem
import org.valkyrienskies.clockwork.content.curiosities.spring.SpringItem

import com.simibubi.create.AllTags
import com.simibubi.create.AllTags.AllItemTags
import com.simibubi.create.content.equipment.goggles.GogglesItem
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem
import com.simibubi.create.foundation.data.AssetLookup
import com.tterrag.registrate.util.entry.ItemEntry
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.Item
import net.minecraft.world.item.Rarity
import net.minecraft.world.item.RecordItem
import net.minecraft.world.item.Tiers
import org.valkyrienskies.clockwork.ClockworkMod.REGISTRATE
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.item.BladeItem
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.item.BladeItemRenderer
import org.valkyrienskies.clockwork.content.curiosities.WanderliteCrystal
import org.valkyrienskies.clockwork.content.curiosities.rope.RopeKnotItem
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableItem
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantItem
import org.valkyrienskies.clockwork.content.curiosities.WanderliteCubeItemRenderer
import org.valkyrienskies.clockwork.content.curiosities.WanderliteItem
import org.valkyrienskies.clockwork.content.curiosities.WanderlustMusicDisc
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautBootsItem
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautGogglesItem
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautGogglesRenderer
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautJacketItem
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautJumpersItem
import org.valkyrienskies.clockwork.content.curiosities.tools.drill.HandheldDrillRenderer
import org.valkyrienskies.clockwork.content.curiosities.tools.drill.HandheldMechanicalDrill
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandItemRenderer
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.CreativeGravitronItem
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronItem
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronItemRenderer
import org.valkyrienskies.clockwork.content.curiosities.tools.saw.HandheldMechanicalSaw
import org.valkyrienskies.clockwork.content.curiosities.tools.saw.HandheldSawRenderer
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandItem
import org.valkyrienskies.clockwork.content.curiosities.tools.screwdriver.ScrewdriverItem
import org.valkyrienskies.clockwork.content.kinetics.universal_shaft.UniversalShaftItem
import org.valkyrienskies.clockwork.content.logistics.gas.backtank.GasBackTankItem
import org.valkyrienskies.clockwork.content.logistics.gas.backtank.GasBacktankItemRenderer
import org.valkyrienskies.clockwork.content.physicalities.extendon.ExtendonHoseItem
import org.valkyrienskies.clockwork.platform.CWItem
import org.valkyrienskies.clockwork.util.builder.ClockworkRegistrate
import java.util.function.Supplier

object ClockworkItems {
    private val legacyWheelTypes = listOf(TireType.HONEY, TireType.FROST, TireType.FLOAT, TireType.CARVER, TireType.GOO, TireType.GUMMY)
    val WHEELS = (listOf(TireType.RUBBER, TireType.WOOD) + legacyWheelTypes).associateWith { type ->
        WheelSize.entries.associateWith { wheel(it, type) }
    }
    @JvmField
    val SMALL_WHEEL = WHEELS.getValue(TireType.RUBBER).getValue(WheelSize.SMALL)
    @JvmField
    val MEDIUM_WHEEL = WHEELS.getValue(TireType.RUBBER).getValue(WheelSize.MEDIUM)
    @JvmField
    val LARGE_WHEEL = WHEELS.getValue(TireType.RUBBER).getValue(WheelSize.LARGE)
    @JvmField
    val SMALL_HONEY_WHEEL = WHEELS.getValue(TireType.HONEY).getValue(WheelSize.SMALL)
    @JvmField
    val MEDIUM_HONEY_WHEEL = WHEELS.getValue(TireType.HONEY).getValue(WheelSize.MEDIUM)
    @JvmField
    val LARGE_HONEY_WHEEL = WHEELS.getValue(TireType.HONEY).getValue(WheelSize.LARGE)

    @JvmField
    val TAR = REGISTRATE.item<Item>("tar") { Item(it!!) }
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).model(AssetLookup.existingItemModel()).register()

    @JvmField
    val AIR_PUMP = REGISTRATE.item<AirPumpItem>("air_pump") { AirPumpItem(it!!) }
        .properties { it.durability(256) }.tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .transform(ClockworkRegistrate.customRenderedItem { Supplier { AirPumpRenderer() } })
        .model(AssetLookup.existingItemModel()).register()

    val TIRES = TireType.builtIns.filter { it != TireType.WOOD }.associateWith { type ->
        val id = if (type == TireType.RUBBER) "tire" else "${type.id.path}_tire"
        REGISTRATE.item<TireItem>(id) { TireItem(it!!, type) }.properties { it.stacksTo(16) }
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).model(AssetLookup.existingItemModel()).register()
    }

    private fun wheel(size: WheelSize, type: TireType): ItemEntry<WheelItem> {
        val id = if (type == TireType.RUBBER) size.id else size.id.replace("_wheel", "_${type.id.path}_wheel")
        val builder = REGISTRATE.item<WheelItem>(id) { WheelItem(it!!, size, type.takeUnless { it == TireType.RUBBER }) }
            .properties { it.stacksTo(16) }
        if (type !in legacyWheelTypes) builder.tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        if (type != TireType.RUBBER && type != TireType.HONEY)
            builder.transform(ClockworkRegistrate.customRenderedItem { Supplier { WheelItemRenderer() } })
        return builder.model(AssetLookup.existingItemModel()).register()
    }

    @JvmField
    val EMPTY_BLUEPRINT = REGISTRATE.item<EmptyBlueprintItem>("empty_blueprint") { EmptyBlueprintItem(it!!) }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO).model(AssetLookup.existingItemModel()).register()

    @JvmField
    val VDEX_BLUEPRINT = REGISTRATE.item<VdexBlueprintItem>("vdex_blueprint") { VdexBlueprintItem(it!!) }
        .properties { it.stacksTo(1) }.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel()).register()


    @JvmField
    val LUBRICANT = REGISTRATE.item<LubricantItem>("lubricant") {
        LubricantItem(it!!)
    }.properties { it.durability(256) }.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel()).register()

    @JvmField
    val STRUT = REGISTRATE.item<StrutItem>("strut") { StrutItem(it!!) }
        .properties { it.stacksTo(16) }.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel()).register()

    @JvmField
    val SPRING = REGISTRATE.item<SpringItem>("spring") {
        SpringItem(it!!)
    }.properties { it.stacksTo(16) }.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel()).register()

    @JvmField
    val THINKABLE: ItemEntry<ThinkableItem> = REGISTRATE.item("thinkable", ::ThinkableItem)
        .properties { it.stacksTo(1) }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel())
        .register()

    @JvmField
    val HARPOON: ItemEntry<Item> = REGISTRATE.item<Item>("harpoon") { Item(it!!) }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel())
        .register()

    @JvmField
    val ROPE_KNOT: ItemEntry<RopeKnotItem> = REGISTRATE.item<RopeKnotItem>("rope_knot") { RopeKnotItem(it!!) }
        .properties { it.stacksTo(16) }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel())
        .register()

    @JvmField
    val WANDERLUST_DISC: ItemEntry<WanderlustMusicDisc> =
        REGISTRATE.item<WanderlustMusicDisc>("music_disc_wanderlust") { properties: Item.Properties? ->
            WanderlustMusicDisc(properties!!)
        }
            .properties { it.rarity(Rarity.EPIC).stacksTo(1) }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .tag(ItemTags.MUSIC_DISCS)
            .register()

    @JvmField
    val THINKING_WITH_VOXELS_DISC: ItemEntry<RecordItem> =
        REGISTRATE.item<RecordItem>("music_disc_thinking_with_voxels") { properties ->
            object : RecordItem(8, ClockworkSounds.THINKING_WITH_VOXELS.mainEvent!!, properties!!, 112) {}
        }
            .properties { it.rarity(Rarity.EPIC).stacksTo(1) }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .model(AssetLookup.existingItemModel())
            .tag(ItemTags.MUSIC_DISCS)
            .register()

    @JvmField
    val GATEMAKYR: ItemEntry<GatemakyrItem> =
        REGISTRATE.item<GatemakyrItem>("gatemakyr") { properties -> GatemakyrItem(properties!!) }
            .properties { it.stacksTo(1).rarity(Rarity.RARE) }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { GatemakyrItemRenderer() } })
            .model(AssetLookup.itemModelWithPartials())
            .register()

    @JvmField
    val GRAVITRON: ItemEntry<GravitronItem> =
        REGISTRATE.item<GravitronItem>("gravitron") { properties: Item.Properties? ->
            GravitronItem(properties!!)
        }
            .properties {
                it.stacksTo(1)
                it.rarity(Rarity.UNCOMMON)
            }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { GravitronItemRenderer() } })
            .tag(AllTags.AllItemTags.WRENCH.tag)
            .model(AssetLookup.itemModelWithPartials())
            .register()

    @JvmField
    val CREATIVE_GRAVITRON: ItemEntry<CreativeGravitronItem> =
        REGISTRATE.item<CreativeGravitronItem>("creative_gravitron") { properties: Item.Properties? ->
            CreativeGravitronItem(properties!!)
        }
            .properties {
                it.stacksTo(1)
                it.rarity(Rarity.RARE)
            }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { GravitronItemRenderer() } })
            .tag(AllTags.AllItemTags.WRENCH.tag)
            .register()

    @JvmField
    val WANDERLITE_CUBE: ItemEntry<WanderliteItem> =
        REGISTRATE.item<WanderliteItem>("wanderlite_cube") { properties: Item.Properties? ->
            WanderliteItem(properties!!)
        }
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { WanderliteCubeItemRenderer(false) } })
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()

    @JvmField
    val WANDERLITE_MATRIX: ItemEntry<WanderliteItem> =
        REGISTRATE.item<WanderliteItem>("wanderlite_matrix") { properties: Item.Properties? ->
            WanderliteItem(properties!!)
        }
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { WanderliteCubeItemRenderer(true) } })
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()


    @JvmField
    val INCOMPLETE_WANDERWAND: ItemEntry<CWItem> =
        REGISTRATE.item<CWItem>("incomplete_wanderwand") { properties: Item.Properties? ->
            CWItem(properties!!)
        }
            .properties {
                it.stacksTo(1)
                it.rarity(Rarity.UNCOMMON)
            }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { WanderwandItemRenderer() } })
            .tag(AllTags.AllItemTags.WRENCH.tag)
            .model(AssetLookup.itemModelWithPartials())
            .register()


    @JvmField
    val PROPELLER_BLADE: ItemEntry<BladeItem> = REGISTRATE.item("propeller_blade") { properties: Item.Properties? ->
        BladeItem(Tiers.WOOD, 2, 0.4f, properties!!)
    }
        .properties {
            it.durability(100)
        }
        .transform(ClockworkRegistrate.customRenderedItem { Supplier { BladeItemRenderer() } })
        .tag(ClockworkTags.AllItemTags.PROP_BLADE.tag)
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .register()

    @JvmField
    val WIDE_PROPELLER_BLADE: ItemEntry<BladeItem> = REGISTRATE.item("wide_propeller_blade") { properties: Item.Properties? ->
        BladeItem(Tiers.WOOD, 4, 0.2f, properties!!)
    }
        .properties {
            it.durability(200)
        }
        .transform(ClockworkRegistrate.customRenderedItem { Supplier { BladeItemRenderer() } })
        .tag(ClockworkTags.AllItemTags.PROP_BLADE.tag)
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .register()

    @JvmField
    val WANDERWAND: ItemEntry<WanderwandItem> =
        REGISTRATE.item<WanderwandItem>("wanderwand") { properties: Item.Properties? ->
            WanderwandItem(properties!!)
        }
            .properties {
                it.stacksTo(1)
                it.rarity(Rarity.UNCOMMON)
            }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { WanderwandItemRenderer() } })
            .tag(AllTags.AllItemTags.WRENCH.tag)
            .model(AssetLookup.itemModelWithPartials())
            .register()

    @JvmField
    val WANDERLITE_SPIDER_SPAWN_EGG = REGISTRATE.item("wanderlite_spider_spawn_egg", ::WanderliteSpiderSpawnEggItem)
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.existingItemModel())
        .register()

    @JvmField
    val WANDERLITE_CRYSTAL: ItemEntry<WanderliteCrystal> = REGISTRATE.item("wanderlite_crystal") { properties: Item.Properties? ->
        WanderliteCrystal(properties!!)
    }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .register()

    @JvmField
    val SCREWDRIVER: ItemEntry<ScrewdriverItem> =
        REGISTRATE.item<ScrewdriverItem>("screwdriver") { properties: Item.Properties? ->
            ScrewdriverItem(properties!!)
        }
            .properties {
                it.stacksTo(1)
            }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .tag(AllTags.AllItemTags.WRENCH.tag)
            .model(AssetLookup.existingItemModel())
            .register()

    @JvmField
    val GAS_BANKTANK: ItemEntry<GasBackTankItem> = REGISTRATE.item<GasBackTankItem>("gas_backtank") { properties: Item.Properties? ->
        GasBackTankItem(ClockworkBlocks.GAS_BACKTANK.get(), properties!!)
    }
        .properties { properties: Item.Properties ->
            properties.stacksTo(1)
        }
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .transform(ClockworkRegistrate.customRenderedItem { Supplier { GasBacktankItemRenderer() } })
        .tag(AllItemTags.PRESSURIZED_AIR_SOURCES.tag)
        .register()

    @JvmField
    val UNIVERSAL_SHAFT_ITEM: ItemEntry<UniversalShaftItem> =
        REGISTRATE.item<UniversalShaftItem>("universal_shaft_item") { properties: Item.Properties? ->
            UniversalShaftItem(properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()

    @JvmField
    val EXTENDON_HOSE: ItemEntry<ExtendonHoseItem> =
        REGISTRATE.item<ExtendonHoseItem>("extendon_hose") { properties: Item.Properties? ->
            ExtendonHoseItem(properties!!)
        }
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .register()

    @JvmField
    val AERONAUT_GOGGLES: ItemEntry<AeronautGogglesItem> =
        REGISTRATE.item<AeronautGogglesItem>("aeronaut_goggles") { properties: Item.Properties? ->
            AeronautGogglesItem(properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .model(AssetLookup.itemModelWithPartials())
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { AeronautGogglesRenderer() } })
            .register()

    @JvmField
    val AERONAUT_JACKET: ItemEntry<AeronautJacketItem> =
        REGISTRATE.item<AeronautJacketItem>("aeronaut_jacket") { properties: Item.Properties? ->
            AeronautJacketItem(properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()

    @JvmField
    val AERONAUT_JUMPERS: ItemEntry<AeronautJumpersItem> =
        REGISTRATE.item<AeronautJumpersItem>("aeronaut_jumpers") { properties: Item.Properties? ->
            AeronautJumpersItem(properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()

    @JvmField
    val AERONAUT_BOOTS: ItemEntry<AeronautBootsItem> =
        REGISTRATE.item<AeronautBootsItem>("aeronaut_boots") { properties: Item.Properties? ->
            AeronautBootsItem(properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .register()

    @JvmField
    val HANDHELD_DRILL: ItemEntry<HandheldMechanicalDrill> =
        REGISTRATE.item<HandheldMechanicalDrill>("handheld_drill") { properties: Item.Properties? ->
            HandheldMechanicalDrill(Tiers.NETHERITE, 1, 1f, properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { HandheldDrillRenderer() } })
            .tag(ClockworkTags.AllItemTags.DISABLE_SWING_ANIMATION.tag)
            .model(AssetLookup.itemModelWithPartials())
            .register()

    @JvmField
    val HANDHELD_SAW: ItemEntry<HandheldMechanicalSaw> =
        REGISTRATE.item<HandheldMechanicalSaw>("handheld_saw") { properties: Item.Properties? ->
            HandheldMechanicalSaw(Tiers.NETHERITE, 4f, 1f, properties!!)
        }
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(ClockworkRegistrate.customRenderedItem { Supplier { HandheldSawRenderer() } })
            .tag(ClockworkTags.AllItemTags.DISABLE_SWING_ANIMATION.tag)
            .model(AssetLookup.itemModelWithPartials())
            .register()

    @JvmField
    val INCOMPLETE_COMPRESSIBLE_SHAFT: ItemEntry<SequencedAssemblyItem> = sequencedIngredient("incomplete_telescoping_mechanism")

    @JvmField
    val INCOMPLETE_HOSE_SPOOL: ItemEntry<SequencedAssemblyItem> = sequencedIngredient("incomplete_hose_spool")

    @JvmField
    val TRIODE : ItemEntry<Item> = ingredient("triode")

    @JvmStatic
    private fun sequencedIngredient(name: String): ItemEntry<SequencedAssemblyItem>  {
        return REGISTRATE.item(name, ::SequencedAssemblyItem)
            .register();
    }

    @JvmStatic
    private fun ingredient(name: String): ItemEntry<Item> {
        return REGISTRATE.item(name, ::Item)
            .register();
    }

    @JvmStatic
    fun register() {
        GogglesItem.addIsWearingPredicate { player -> AERONAUT_GOGGLES.isIn(player.getItemBySlot(EquipmentSlot.HEAD))  }
    }
}
