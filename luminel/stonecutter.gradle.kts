plugins {
    id("dev.kikugie.stonecutter")
}

// The node the IDE shows and runs; switch with the "Set active project to ..." tasks, and back before committing.
stonecutter active "1.21.11-neoforge"

stonecutter parameters {
    // `//? if fabric` and `//? if neoforge` in the sources, from the loader half of the node's name. What differs
    // between Minecraft versions goes in `//? if <26.1` blocks, plain renames (replacements.string), or
    // a version tree of its own.
    val loader = current.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge")

    // 26.3 moved the GPU API from com.mojang.blaze3d to com.mojang.renderpearl.api, and its shaders import with
    // #include; the sources name what 1.21.11 has.
    val renderpearl = "com.mojang.renderpearl.api"
    val movedIn263 = mapOf(
        "com.mojang.blaze3d.GpuFormat" to "$renderpearl.GpuFormat",
        "com.mojang.blaze3d.PrimitiveTopology" to "$renderpearl.pipeline.PrimitiveTopology",
        "com.mojang.blaze3d.buffers.GpuBuffer" to "$renderpearl.buffers.GpuBuffer",
        "com.mojang.blaze3d.pipeline.BindGroupLayout" to "$renderpearl.pipeline.BindGroupLayout",
        "com.mojang.blaze3d.pipeline.BlendFunction" to "$renderpearl.pipeline.BlendFunction",
        "com.mojang.blaze3d.pipeline.ColorTargetState" to "$renderpearl.pipeline.ColorTargetState",
        "com.mojang.blaze3d.pipeline.RenderPipeline" to "$renderpearl.pipeline.RenderPipeline",
        "com.mojang.blaze3d.platform.BlendFactor" to "$renderpearl.pipeline.BlendFactor",
        "com.mojang.blaze3d.shaders.UniformType" to "$renderpearl.pipeline.UniformType",
        "com.mojang.blaze3d.systems.CommandEncoder" to "$renderpearl.commands.CommandEncoder",
        "com.mojang.blaze3d.systems.GpuDevice" to "$renderpearl.device.GpuDevice",
        "com.mojang.blaze3d.systems.GpuQueryPool" to "$renderpearl.commands.GpuQueryPool",
        "com.mojang.blaze3d.systems.RenderPass" to "$renderpearl.commands.RenderPass",
        "com.mojang.blaze3d.textures." to "$renderpearl.textures.",
        "#moj_import <" to "#include <",
    )
    replacements {
        movedIn263.forEach { (before, from263) ->
            string(current.parsed >= "26.3") { replace(before, from263) }
        }
    }
}

// The shaders' headers differ between versions too, so they take `//? if` as Java does.
stonecutter handlers {
    inherit("java", "fsh", "vsh")
}
