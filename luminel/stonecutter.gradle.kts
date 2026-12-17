plugins {
    id("dev.kikugie.stonecutter")
}

// The node the IDE shows and runs; switch with the "Set active project to ..." tasks, and back before committing.
stonecutter active "1.21.11-neoforge"

stonecutter parameters {
    // Loader constants from the second half of the node's name.
    val loader = current.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge", "forge")
    constants.put("veil", project.hasProperty("veil_version"))

    // 26.3 moved the GPU API to com.mojang.renderpearl.api and imports shaders with #include; sources name 1.21.11's.
    val renderpearl = "com.mojang.renderpearl.api"
    val movedIn263 = mapOf(
        "com.mojang.blaze3d.GpuFormat" to "$renderpearl.GpuFormat",
        "com.mojang.blaze3d.PrimitiveTopology" to "$renderpearl.pipeline.PrimitiveTopology",
        "com.mojang.blaze3d.buffers.GpuBuffer" to "$renderpearl.buffers.GpuBuffer",
        "com.mojang.blaze3d.pipeline.BindGroupLayout" to "$renderpearl.pipeline.BindGroupLayout",
        "com.mojang.blaze3d.pipeline.BlendFunction" to "$renderpearl.pipeline.BlendFunction",
        "com.mojang.blaze3d.pipeline.ColorTargetState" to "$renderpearl.pipeline.ColorTargetState",
        "com.mojang.blaze3d.pipeline.DepthStencilState" to "$renderpearl.pipeline.DepthStencilState",
        "com.mojang.blaze3d.pipeline.RenderPipeline" to "$renderpearl.pipeline.RenderPipeline",
        "com.mojang.blaze3d.platform.BlendFactor" to "$renderpearl.pipeline.BlendFactor",
        "com.mojang.blaze3d.platform.CompareOp" to "$renderpearl.pipeline.CompareOp",
        "com.mojang.blaze3d.shaders.UniformType" to "$renderpearl.pipeline.UniformType",
        "com.mojang.blaze3d.systems.CommandEncoder" to "$renderpearl.commands.CommandEncoder",
        "com.mojang.blaze3d.systems.GpuDevice" to "$renderpearl.device.GpuDevice",
        "com.mojang.blaze3d.systems.GpuQueryPool" to "$renderpearl.commands.GpuQueryPool",
        "com.mojang.blaze3d.systems.RenderPass" to "$renderpearl.commands.RenderPass",
        "com.mojang.blaze3d.textures." to "$renderpearl.textures.",
        "#moj_import <" to "#include <",
    )
    replacements {
        // Forge reuses only the selected vanilla hooks. Keep them in its own mixin package.
        string(loader == "forge") {
            replace("package dev.luminel.platform.fabric.mixin;", "package dev.luminel.platform.forge.mixin;")
        }
        // Before the resource location factories, the same arguments went to constructors.
        listOf("fromNamespaceAndPath", "parse", "withDefaultNamespace").forEach { factory ->
            string(current.parsed < "1.21.1") {
                replace("ResourceLocation.$factory(", "dev.luminel.Locations.$factory(")
            }
        }
        string(current.parsed < "1.21.1") { replace("Math.clamp(", "dev.luminel.Bounds.clamp(") }
        movedIn263.forEach { (before, from263) ->
            string(current.parsed >= "26.3") { replace(before, from263) }
        }
    }
}

// The shaders' headers differ between versions too, so they take `//? if` as Java does.
stonecutter handlers {
    inherit("java", "fsh", "vsh")
}
