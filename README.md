# lightspike

Working codename for a coloured-light library for Minecraft mods: other mods add lights through one small client
API, and the library draws them with whichever backend the game in hand supports (its own renderer, or Veil where
present), or reports that none can. The real name comes before anything is published.

This repository starts as a spike: our own renderer on Minecraft 1.21.11 (NeoForge), lighting from the depth buffer
alone, judged by screenshots and frame cost.
