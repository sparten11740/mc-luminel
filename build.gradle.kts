// Each node applies what it needs; the plugin versions are pinned once here.
plugins {
    id("net.neoforged.moddev") version "2.0.148" apply false
    // The remapping Loom for the obfuscated 1.21.x, the plain one for 26.1 on; loom-back-compat picks per node.
    id("net.fabricmc.fabric-loom-remap") version "1.19.1" apply false
    id("net.fabricmc.fabric-loom") version "1.19.1" apply false
    id("dev.kikugie.loom-back-compat") version "0.4.3" apply false
}

tasks.named<Wrapper>("wrapper") {
    distributionType = Wrapper.DistributionType.BIN
}
