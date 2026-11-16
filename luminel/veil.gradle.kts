// Veil, compiled against where the node's Minecraft has it (1.21.1) and never bundled: the node's gradle.properties
// names the Veil release to compile against (`veil_version`, 4.4.0, the first with spot lights, which the backend asks
// for only where compat/Veil finds 4.4 on; every other call it makes 4.3.0 has, the first Luminel draws with), and
// Luminel touches it only once compat/Veil has found it installed. Veil's own Maven repository serves it, with the
// Molang compiler its framebuffer definitions name, which Veil's jar nests; the rest of what Veil depends on is left
// out. Applied by every loader's build, after it sets extra["veilConfiguration"].
val veilVersion = findProperty("veil_version")?.toString()
// The Molang compiler Veil 4.4.0 is built with, as its published POM names it.
val molangVersion = "3.1.1.19"
val minecraft = property("minecraft_version").toString()
val loader = name.substringAfterLast('-')

if (veilVersion != null) {
    val configuration = extra["veilConfiguration"].toString()
    repositories {
        exclusiveContent {
            forRepository {
                maven("https://maven.blamejared.com") { name = "Veil's releases" }
            }
            filter {
                includeGroup("foundry.veil")
                includeGroup("gg.moonflower")
            }
        }
    }
    dependencies {
        add(configuration, "foundry.veil:veil-$loader-$minecraft:$veilVersion") { isTransitive = false }
        add("compileOnly", "gg.moonflower:molang-compiler:$molangVersion") { isTransitive = false }
    }
}
