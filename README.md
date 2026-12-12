
Installation information
=======

This template repository can be directly cloned to get you started with a new
mod. Simply create a new repository cloned from this one, by following the
instructions provided by [GitHub](https://docs.github.com/en/repositories/creating-and-managing-repositories/creating-a-repository-from-a-template).

Once you have your clone, simply open the repository in the IDE of your choice. The usual recommendation for an IDE is either IntelliJ IDEA or Eclipse.

If at any point you are missing libraries in your IDE, or you've run into problems you can
run `gradlew --refresh-dependencies` to refresh the local cache. `gradlew clean` to reset everything 
{this does not affect your code} and then start the process again.

Mapping Names:
============
By default, the MDK is configured to use the official mapping names from Mojang for methods and fields 
in the Minecraft codebase. These names are covered by a specific license. All modders should be aware of this
license. For the latest license text, refer to the mapping file itself, or the reference copy here:
https://github.com/NeoForged/NeoForm/blob/main/Mojang.md

Additional Resources: 
==========
Community Documentation: https://docs.neoforged.net/  
NeoForged Discord: https://discord.neoforged.net/

## Unknown Realm shader packs

Shenron Void uses the same camera-centred sky meshes with or without Iris. A
pack that replaces the background during deferred rendering needs a dimension
profile to preserve those meshes. The adapter tool creates a separate pack
for Iris 1.8 on Minecraft 1.21.1.

```powershell
python tools/build_unknown_realm_shaderpack.py "<shaderpacks>/<original-pack>.zip" --output "<shaderpacks>"
```

Select the generated `+ShenronVoid.zip` file in Iris. The tool accepts
Complementary Reimagined r5.9, Complementary Unbound r5.8.1, and BSL v10.1.5.
It adds a `shenron_realm` profile with its own sky, deferred and composite
passes. Existing packs and Iris settings stay in place.

With an unadapted pack, the buffered sky uses the pack's entity material.
The pack still controls procedural clouds, fog, and any later sky replacement.
The opposite-boundary terrain and object preview uses vanilla chunk buffers.
On Sodium or Iris, the client reports the seam fallback and the server keeps
the normal vertical wrap.
