// The plugin versions are pinned once here; the node's build applies what it needs.
plugins {
    id("net.neoforged.moddev") version "2.0.148" apply false
}

tasks.named<Wrapper>("wrapper") {
    distributionType = Wrapper.DistributionType.BIN
}
