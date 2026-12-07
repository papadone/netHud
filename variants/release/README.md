Release uses shared src/res only. No extra Java classes or resources are needed.
The build removes // #if DEVELOPMENT regions before javac. The shared manifest
has debuggable=false. See ../../docs/BUILDING.md and tools/source_sets.py.
