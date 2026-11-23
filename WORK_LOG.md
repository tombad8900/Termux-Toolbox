# Work Log

سجل زمني تراكمي. أضف سجلات جديدة في النهاية ولا تمحُ السجلات السابقة.

## 2026-11-22 — إنشاء نظام ذاكرة المشروع
- الهدف: منع فقدان القرارات والتقدم والتغييرات بين جلسات ChatGPT.
- تمت مراجعة AGENTS.md وملفات MainActivity وTermuxCommandClient وTermuxResultReceiver وTermuxLocalBridgeClient.
- الحالة المعمارية: تنفيذ RUN_COMMAND موجود؛ سجل العمليات الحالي ليس محرك مهام دائمًا.
- فحص البناء الأساسي: `gradle assembleDebug` — BUILD SUCCESSFUL خلال 2m 13s.
- تحذيرات Gradle deprecation موجودة ولم تمنع البناء.
- لم يبدأ بعد تنفيذ كود نظام الذاكرة أو محرك المهام.

## 2026-11-22 09:40:35 +0300 — Checkpoint
- المنجز: إنشاء ملفات الذاكرة الثلاثة وإضافة قواعد الاستمرارية إلى AGENTS.md؛ نجاح فحص صياغة السكربت وتشغيل show
- التحقق: bash -n أعاد SYNTAX_OK؛ أمر show عمل؛ لم يكن checkpoint قد اختُبر قبل هذه المرحلة
- الفرع: main
- Commit: 59d6f2e Merge remote-tracking branch 'origin/main'
- التالي: مراجعة قواعد تجاهل ملفات البناء في Git، ثم استكمال اختبار الاستمرارية بين الجلسات
- حالة الملفات:
```
## main...origin/main
 M .gradle/9.9.1/executionHistory/executionHistory.bin
 M .gradle/9.9.1/executionHistory/executionHistory.lock
 M .gradle/9.9.1/fileHashes/fileHashes.bin
 M .gradle/9.9.1/fileHashes/fileHashes.lock
 M .gradle/9.9.1/fileHashes/resourceHashesCache.bin
 M .gradle/buildOutputCleanup/buildOutputCleanup.lock
 M .gradle/buildOutputCleanup/cache.properties
 M .gradle/buildOutputCleanup/outputFiles.bin
 M AGENTS.md
 M app/build/intermediates/app_metadata/debug/writeDebugAppMetadata/app-metadata.properties
 D app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/MainActivity$resultReceiver$1.class
 M app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/MainActivity.class
 M app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/TermuxResultReceiver$Companion.class
 M app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/TermuxResultReceiver.class
 M app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_1/graph.bin
 M app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_2/graph.bin
 M app/build/intermediates/dex/debug/mergeExtDexDebug/classes.dex
 M app/build/intermediates/dex/debug/mergeProjectDexDebug/0/classes.dex
 M app/build/intermediates/dex/debug/mergeProjectDexDebug/8/classes.dex
 M app/build/intermediates/global_synthetics_dex/debug/generateDebugGlobalSynthetics/classes.dex
 M app/build/intermediates/incremental/debug/mergeDebugResources/compile-file-map.properties
 M app/build/intermediates/incremental/debug/packageDebugResources/compile-file-map.properties
 M app/build/intermediates/incremental/mergeDebugAssets/merger.xml
 M app/build/intermediates/incremental/packageDebug/tmp/debug/dex-renamer-state.txt
 M app/build/intermediates/incremental/packageDebug/tmp/debug/zip-cache/androidResources
 M app/build/intermediates/linked_resources_binary_format/debug/processDebugResources/linked-resources-binary-format-debug.ap_
 M app/build/intermediates/manifest_merge_blame_file/debug/processDebugMainManifest/manifest-merger-blame-debug-report.txt
 M app/build/intermediates/merged_java_res/debug/mergeDebugJavaResource/base.jar
 M app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml
 M app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml
 M app/build/intermediates/packaged_manifests/debug/processDebugManifestForPackage/AndroidManifest.xml
 M app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/2398ff4748bdd487f7aab1b252ead920b94ba2078e485bb67c0dff8ddf742e85_1.jar
 D app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/MainActivity$resultReceiver$1.dex
 M app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/MainActivity.dex
 M app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/TermuxResultReceiver$Companion.dex
 M app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/TermuxResultReceiver.dex
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/counters.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.keystream
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.keystream.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.len
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.values.at
 M app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab_i
 M app/build/kotlin/compileDebugKotlin/cacheable/last-build.bin
 M app/build/kotlin/compileDebugKotlin/classpath-snapshot/shrunk-classpath-snapshot.bin
 M app/build/outputs/apk/debug/app-debug.apk
 M app/build/outputs/logs/manifest-merger-debug-report.txt
 M build.gradle.kts
 M build/reports/problems/problems-report.html
?? .gitignore
?? .toolbox-backups/
?? .toolbox-nano-build-final.log
?? PROJECT_MEMORY.md
?? SESSION_HANDOFF.md
?? WORK_LOG.md
?? app/src/main/assets/__pycache__/
?? app/src/main/assets/termux-pty-server.py.before_socket_diagnosis
?? "cripts -maxdepth 3 -type f"
?? pty-diagnostic-output.log
?? pty-multiple.log
?? pty-popen-verified.log
?? scripts/
```

## 2026-11-22 11:45:26 +0300 — Checkpoint
- المنجز: إكمال PTY bridge الدائم عبر tmux؛ إضافة التحقق من ملكية الجلسات وإجراء destroy الآمن؛ إصلاح استهداف جلسات tmux واختبار الاستعادة والحذف وحماية الجلسات الخارجية.
- التحقق: نجاح py_compile وgit diff --check واختبار test-tmux-destroy.py واختبار test-termux-local-bridge-pty.py واختبار test-tmux-persistence.py؛ جميعها اجتازت دون أخطاء.
- الفرع: main
- Commit: 59d6f2e Merge remote-tracking branch 'origin/main'
- التالي: مراجعة ربط destroy بواجهة التطبيق، والتحقق من دورة حياة الجلسات والتنقل قبل تعديل الواجهة.
- حالة الملفات:
```
## main...origin/main
D  .gradle/9.9.1/checksums/checksums.lock
D  .gradle/9.9.1/executionHistory/executionHistory.bin
D  .gradle/9.9.1/executionHistory/executionHistory.lock
D  .gradle/9.9.1/fileChanges/last-build.bin
D  .gradle/9.9.1/fileHashes/fileHashes.bin
D  .gradle/9.9.1/fileHashes/fileHashes.lock
D  .gradle/9.9.1/fileHashes/resourceHashesCache.bin
D  .gradle/9.9.1/gc.properties
D  .gradle/buildOutputCleanup/buildOutputCleanup.lock
D  .gradle/buildOutputCleanup/cache.properties
D  .gradle/buildOutputCleanup/outputFiles.bin
D  .gradle/vcs-1/gc.properties
 M AGENTS.md
D  app/build/intermediates/android_res_source_set_path_map/debug/mapDebugSourceSetPaths/file-map.txt
D  app/build/intermediates/annotation_processor_list/debug/javaPreCompileDebug/annotationProcessors.json
D  app/build/intermediates/apk_ide_redirect_file/debug/createDebugApkListingFileRedirect/redirect.txt
D  app/build/intermediates/app_metadata/debug/writeDebugAppMetadata/app-metadata.properties
D  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/META-INF/app.kotlin_module
D  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/MainActivity$resultReceiver$1.class
D  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/MainActivity.class
D  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/TermuxResultReceiver$Companion.class
D  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/com/tombad8900/termuxtoolbox/TermuxResultReceiver.class
D  app/build/intermediates/compatible_screen_manifest/debug/createDebugCompatibleScreenManifests/output-metadata.json
D  app/build/intermediates/compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar
D  app/build/intermediates/compile_r_class_jar/debug/generateDebugRFile/R.jar
D  app/build/intermediates/compile_symbol_list/debug/generateDebugRFile/R.txt
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_0/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_1/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_2/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/dirs_bucket_3/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/jar_2d5efdf8c7e9a6d60d272749aee997253ddcb21e430f9d34532c74f97d0e88c9_bucket_0/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/jar_2d5efdf8c7e9a6d60d272749aee997253ddcb21e430f9d34532c74f97d0e88c9_bucket_1/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/jar_2d5efdf8c7e9a6d60d272749aee997253ddcb21e430f9d34532c74f97d0e88c9_bucket_2/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/currentProject/jar_2d5efdf8c7e9a6d60d272749aee997253ddcb21e430f9d34532c74f97d0e88c9_bucket_3/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/externalLibs/dirs_bucket_0/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/externalLibs/dirs_bucket_1/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/externalLibs/dirs_bucket_2/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/externalLibs/dirs_bucket_3/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/mixedScopes/dirs_bucket_0/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/mixedScopes/dirs_bucket_1/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/mixedScopes/dirs_bucket_2/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/mixedScopes/dirs_bucket_3/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/otherProjects/dirs_bucket_0/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/otherProjects/dirs_bucket_1/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/otherProjects/dirs_bucket_2/graph.bin
D  app/build/intermediates/desugar_graph/debug/dexBuilderDebug/out/otherProjects/dirs_bucket_3/graph.bin
D  app/build/intermediates/dex/debug/mergeExtDexDebug/classes.dex
D  app/build/intermediates/dex/debug/mergeProjectDexDebug/0/classes.dex
D  app/build/intermediates/dex/debug/mergeProjectDexDebug/8/classes.dex
D  app/build/intermediates/dex_archive_input_jar_hashes/debug/dexBuilderDebug/out
D  app/build/intermediates/dex_number_of_buckets_file/debug/dexBuilderDebug/out
D  app/build/intermediates/global_synthetics_dex/debug/generateDebugGlobalSynthetics/classes.dex
D  app/build/intermediates/incremental/debug/mergeDebugResources/compile-file-map.properties
D  app/build/intermediates/incremental/debug/mergeDebugResources/merger.xml
D  app/build/intermediates/incremental/debug/packageDebugResources/compile-file-map.properties
D  app/build/intermediates/incremental/debug/packageDebugResources/merger.xml
D  app/build/intermediates/incremental/mergeDebugAssets/merger.xml
D  app/build/intermediates/incremental/mergeDebugJniLibFolders/merger.xml
D  app/build/intermediates/incremental/packageDebug/tmp/debug/dex-renamer-state.txt
D  app/build/intermediates/incremental/packageDebug/tmp/debug/zip-cache/androidResources
D  app/build/intermediates/incremental/packageDebug/tmp/debug/zip-cache/javaResources0
D  app/build/intermediates/java_res_compressed_jar/debug/compressDebugJavaRes/java_res.jar
D  app/build/intermediates/linked_resources_binary_format/debug/processDebugResources/linked-resources-binary-format-debug.ap_
D  app/build/intermediates/linked_resources_binary_format/debug/processDebugResources/output-metadata.json
D  app/build/intermediates/local_only_symbol_list/debug/parseDebugLocalResources/R-def.txt
D  app/build/intermediates/manifest_merge_blame_file/debug/processDebugMainManifest/manifest-merger-blame-debug-report.txt
D  app/build/intermediates/merged_java_res/debug/mergeDebugJavaResource/base.jar
D  app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml
D  app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml
D  app/build/intermediates/merged_manifests/debug/processDebugManifest/output-metadata.json
D  app/build/intermediates/navigation_json/debug/extractDeepLinksDebug/navigation.json
D  app/build/intermediates/nested_resources_validation_report/debug/generateDebugResources/nestedResourcesValidationReport.txt
D  app/build/intermediates/packaged_manifests/debug/processDebugManifestForPackage/AndroidManifest.xml
D  app/build/intermediates/packaged_manifests/debug/processDebugManifestForPackage/output-metadata.json
D  app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/2398ff4748bdd487f7aab1b252ead920b94ba2078e485bb67c0dff8ddf742e85_1.jar
D  app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/MainActivity$resultReceiver$1.dex
D  app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/MainActivity.dex
D  app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/TermuxResultReceiver$Companion.dex
D  app/build/intermediates/project_dex_archive/debug/dexBuilderDebug/out/com/tombad8900/termuxtoolbox/TermuxResultReceiver.dex
D  app/build/intermediates/runtime_symbol_list/debug/processDebugResources/R.txt
D  app/build/intermediates/signing_config_versions/debug/writeDebugSigningConfigVersions/signing-config-versions.json
D  app/build/intermediates/stable_resource_ids_file/debug/processDebugResources/stableIds.txt
D  app/build/intermediates/symbol_list_with_package_name/debug/generateDebugRFile/package-aware-r.txt
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/inputs/source-to-output.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-attributes.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/class-fq-name-to-source.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/constants.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/internal-name-to-source.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/proto.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/source-to-classes.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/subtypes.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/jvm/kotlin/supertypes.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/counters.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/file-to-id.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/id-to-file.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.keystream
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.keystream.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.len
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab.values.at
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab_i
D  app/build/kotlin/compileDebugKotlin/cacheable/caches-jvm/lookups/lookups.tab_i.len
D  app/build/kotlin/compileDebugKotlin/cacheable/last-build.bin
D  app/build/kotlin/compileDebugKotlin/classpath-snapshot/shrunk-classpath-snapshot.bin
D  app/build/outputs/apk/debug/app-debug.apk
D  app/build/outputs/apk/debug/output-metadata.json
D  app/build/outputs/logs/manifest-merger-debug-report.txt
 M app/src/main/assets/termux-local-bridge.py
 M app/src/main/java/com/tombad8900/termuxtoolbox/TerminalActivity.kt
 M app/src/main/java/com/tombad8900/termuxtoolbox/TermuxPtySession.kt
 M build.gradle.kts
 M build/reports/problems/problems-report.html
?? .gitignore
?? .toolbox-backups/
?? .toolbox-nano-build-final.log
?? PROJECT_MEMORY.md
?? SESSION_HANDOFF.md
?? WORK_LOG.md
?? app/src/main/assets/__pycache__/
?? app/src/main/assets/termux-local-bridge.py.before_destroy_v2
?? app/src/main/assets/termux-local-bridge.py.before_tmux_persistence
?? app/src/main/assets/termux-local-bridge.py.before_tmux_target_fix
?? app/src/main/assets/termux-pty-server.py.before_socket_diagnosis
?? app/src/main/java/com/tombad8900/termuxtoolbox/TerminalActivity.kt.backup-20261122-100459
?? app/src/main/java/com/tombad8900/termuxtoolbox/TerminalActivity.kt.backup-20261122-102949
?? app/src/main/java/com/tombad8900/termuxtoolbox/TermuxPtySession.kt.before_destroy_v2
?? app/src/main/java/com/tombad8900/termuxtoolbox/TermuxPtySession.kt.before_tmux_persistence
?? "cripts -maxdepth 3 -type f"
?? pty-diagnostic-output.log
?? pty-multiple.log
?? pty-popen-verified.log
?? scripts/
```


## 2026-11-22 — فصل الجلسات المؤقتة عن الجلسات المحفوظة
- سبب ظهور الترقيم من 3: الاسم الافتراضي كان يُحسب من عدد بيانات الجلسات المحفوظة، لا من الجلسات المفتوحة حاليًا.
- سبب سلوك الاستعادة السابق: التطبيق كان يحفظ كل جلسة تلقائيًا ثم يحاول استعادة جميع السجلات عند فتح شاشة الطرفية، حتى لو لم يختر المستخدم حفظها.
- التغيير: بدء التطبيق بجلسة جديدة نظيفة؛ عدم حفظ الجلسة تلقائيًا؛ إضافة زر «الجلسات المحفوظة» لحفظ الجلسة الحالية باسم اختياري أو فتح جلسة محفوظة بالاختيار؛ دعم إزالة سجلها من القائمة دون إنهاء tmux؛ توسيع سجل البيانات المحفوظة إلى 50.
- التغيير: الترقيم الافتراضي يعتمد على عدد الجلسات المفتوحة/قيد الفتح، وليس عدد السجلات المحفوظة.
- التحقق: تمت مراجعة الملف بعد التعديل على GitHub والتأكد من إزالة الاستعادة التلقائية والحفظ التلقائي ووجود مسار الحفظ والاستعادة اليدويين. لم يُنفذ بناء Android أو اختبار تشغيل على الهاتف بعد.

## 2026-11-22 — Command-output capture implementation
- Added private Bash OSC start/end boundaries to newly-created Termux Toolbox tmux sessions while retaining the existing PS0 text and command exit status.
- Added a streaming PTY-byte scanner that stores only the latest command output in a per-session cache file; the copy action reads it off the UI thread and no longer depends on the 6000-line xterm scrollback or the former 1 MB JavaScript bridge limit.
- Existing tmux sessions created before this feature are not injected while running; the app identifies them and asks for a new session, avoiding unsafe input injection into a possibly busy shell.
- Validation status: source-level review only; Android build and device runtime test are still required.

- تحقق إضافي على بيئة تطوير مساعدة: اجتاز hook اختبار `bash -n` واختبار Bash تفاعلي لعلامتي البداية والنهاية والحفاظ على رمز الخروج؛ اجتاز `TerminalCommandCapture.kt` ترجمة `kotlinc` واختبار تدفق بعلامات مجزأة وتكرار بداية ونص يتجاوز 2 MB مع إزالة ANSI. لم يُنفذ بعد بناء Android أو اختبار على الجهاز.


## 2026-11-22 — Fix OSC capture marker escaping
- Root cause: the Python bridge's Bash hook over-escaped `\\033` and `\\007`, causing Bash `printf`/ANSI-C quoting to emit literal escape text instead of OSC control bytes. The hook variable names still contained `tbx`, so the shell-side presence check alone did not reveal the problem.
- Fixed the `PROMPT_CAPTURE_HOOK` start/end marker escapes without changing the preserved PS0 content or capture protocol.
- Validation: executed the exact corrected hook string with Bash; confirmed the emitted byte stream contains exactly one `ESC ] 777;tbx;end BEL` and one `ESC ] 777;tbx;start BEL`, with exit status 0. Android build and on-device copy test remain pending.

## 2026-11-22 — Route command-capture markers through tmux passthrough
- Updated the Bash capture hook to wrap private OSC start/end markers in tmux DCS passthrough when running inside tmux; non-tmux shells retain raw OSC markers.
- Preserved the saved PS0 text and command exit-status handling; the start marker is emitted from PS0 expansion and the end marker from PROMPT_COMMAND.
- Newly-created app-owned tmux panes enable `allow-passthrough on` before the PTY attaches. If enabling it fails, the newly-created session is removed and creation reports an error.
- Changed the capture-session marker value from `1` to `2`; sessions created with the earlier raw-OSC protocol are not misidentified as compatible and must be recreated.
- Kotlin capture parsing was left unchanged because tmux removes the DCS wrapper before forwarding the OSC markers to the PTY stream.
- Validation still pending: Python syntax check, Bash hook behavior, real tmux passthrough, full-output capture (including the 12,000-line case), Android build, and on-device copy test. No build or device test is claimed.


## 2026-11-22 — Strip terminal character-set designation escapes from copied output
- Confirmed from the copied UTF-8 hex dump that Arabic/English bytes and LF separators are intact; the apparent split around Arabic text is bidirectional rendering, not inserted newline bytes.
- Extended the copy-time ANSI/terminal escape filter to remove ISO-2022 character-set designation sequences such as ESC ( B (and corresponding G0/G1/G2/G3 forms), while retaining existing CSI/OSC/DCS filtering and leaving captured bytes, UTF-8 decoding, and newline normalization unchanged.
- Device verification pending: rebuild and confirm ESC(B no longer appears while Arabic, English, punctuation, and line breaks remain unchanged.


## 2026-11-22 — Device verification: terminal charset escape filtering
- Rebuilt the debug APK successfully with Gradle 9.9.2 after the `TerminalCommandCapture.kt` charset-designation filter update.
- Installed/tested build on the Android device using a fresh terminal session and copied the output of `printf 'بداية الاختبار | START 123\nمرحبا بالعالم | HELLO 456\nالنهاية | END 789\n'`.
- Device result: copied text contained all three Arabic/English lines, digits, separators, and line breaks; the stray `ESC(B` sequence was absent. The reported copy output showed no extra blank lines.
- Scope: this verifies removal of the observed character-set escape artifact and preservation of this mixed UTF-8 sample. Large-output stress behavior was not re-tested as part of this fix.


## 2026-11-22 — تنفيذ أولي لنسخ دفعات الأوامر متعددة الأسطر
- سبب المشكلة: زر النسخ كان يقرأ ملف التقاط الأمر الأخير فقط؛ وعند لصق عدة أوامر كأسطر منفصلة كانت بداية كل التقاط جديد تستبدل ملف الأمر السابق.
- التعديل: إضافة كشف إدخال متعدد الأسطر من بيانات xterm المرسلة، وتجميع مقاطع الالتقاط المتتابعة في ملف واحد حتى تنتهي الدفعة؛ الإدخال العادي أحادي السطر يظل على سلوك نسخ الأمر الأخير.
- الملفات: `TerminalCommandCapture.kt` و`TerminalActivity.kt`.
- التحقق: لم يُبنَ التطبيق بعد هذا التعديل؛ يلزم فحص compile واختبار فعلي بلصق دفعة من عدة أوامر ثم نسخها، واختبار منفصل لأمر عادي.
- القيد المقصود: لا تُجمع الأوامر التي يكتبها المستخدم منفردة واحدًا بعد الآخر؛ التجميع خاص بحدث اللصق متعدد الأسطر حتى لا تختلط جلسات العمل المستقلة.


## 2026-11-22 — تشخيص مسار اللصق من الحافظة
- أضيفت طبقة تشخيص مؤقتة داخل واجهة الطرفية لتسجيل أحداث `paste` و`beforeinput` و`input` و`compositionstart/end`، مع تسجيل كل استدعاء `term.onData` وطوله وعدد CR/LF.
- لا يسجل التشخيص نص الأوامر أو محتوى الحافظة؛ يسجل النوع والأطوال وعدد فواصل الأسطر فقط.
- أضيف زر لنسخ تقرير التشخيص إلى الحافظة عبر جسر Android.
- الملفات: `terminal-app.js` و`TerminalActivity.kt`.
- Commits: `742a459`, `f901274`, `7a14898`.
- الحالة: التعديل محفوظ على GitHub؛ لم يُبنَ APK ولم يُختبر على الهاتف بعد. الاختبار المطلوب: مسح التقرير، لصق كتلة من خمسة أسطر مباشرة من الحافظة، ثم نسخ تقرير التشخيص وإرساله.


## 2026-11-22 — إصلاح استمرار التقاط دفعة اللصق عند وصول Enter منفصلًا
- أثبت تقرير تشخيص الهاتف أن لصق الحافظة يصل في استدعاء onData واحد متعدد الأسطر (128 حرفًا و4 LF)، ثم يصل Enter النهائي في استدعاء مستقل يحتوي CR واحدًا.
- السبب: noteInput كان يصنف استدعاء CR-only كإدخال أحادي السطر، فيلغي batchMode قبل اكتمال تنفيذ/التقاط آخر أمر في الدفعة.
- الإصلاح: تجاهل إدخالات فواصل الأسطر الخالصة التي لا تحتوي نصًا؛ بذلك يبقى وضع الدفعة فعالًا عبر Enter المنفصل. أول إدخال فعلي لاحق لأمر عادي ما زال يعيد وضع النسخ إلى آخر أمر منفرد.
- Commit: 7a03eeffc442d0ea071e8f363dee98f89c0dbbcc.
- التحقق: مراجعة مصدرية للتغيير فقط؛ يلزم بناء Android واختبار هاتف لنسخ الدفعة كاملة، ثم اختبار أمر منفرد للتأكد من عدم دمج المخرجات.


## 2026-11-22 — إصلاح الحفاظ على التقاط أول أمر في دفعة اللصق
- أثبت اختبار الهاتف أن تعديل Enter المنفصل وحده غير كافٍ: أول علامة في الدفعة كانت مفقودة، ثم لم تتوفر مخرجات قابلة للنسخ للأمر المنفرد اللاحق.
- السبب المحدد في دورة الالتقاط: عند وصول اللصق متعدد الأسطر قد تكون علامة PS0 قد فتحت الالتقاط بالفعل عند الموجّه. استدعاء `noteInput` كان يستدعي `finishCapture()` ثم يفرغ الملف؛ وهذا يغلق فترة الالتقاط الحالية، ولا تصل علامة PS0 جديدة قبل تنفيذ الأمر الأول، فتضيع مخرجاته.
- التعديل: إضافة `resetForBatch()` لتفريغ ملف النتائج مع إبقاء فترة الالتقاط الحالية مفتوحة وإعادة فتح تدفق الكتابة، بدل إنهاء الالتقاط قبل أول أمر.
- الملف: `app/src/main/java/com/tombad8900/termuxtoolbox/TerminalCommandCapture.kt`.
- Commit: `0cac9edaee22c1c1dc372ffc21d98fcb48407368`.
- الحالة: مراجعة مصدرية بعد الحفظ على GitHub فقط؛ لم يُبنَ APK ولم يُختبر هذا الإصلاح على الهاتف بعد.


## 2026-11-22 — إضافة تشخيص مؤقت لفقد مخرجات دفعات اللصق
- أضيفت سجلات Android بالوسم `TBX_CAPTURE` داخل `TerminalCommandCapture` لتتبع `noteInput` و`resetForBatch` و`accept` وعلامتي `START/END` وانتقالي `beginCapture/finishCapture`.
- تسجل البيانات الوصفية فقط: عدد البايتات، عدد الأسطر غير الفارغة، حالة الالتقاط والدفعة، اسم الخيط، وطول الملف؛ لا تسجل نص الأوامر أو المخرجات.
- لم يتغير منطق الالتقاط عمدًا؛ هذا تعديل تشخيصي مؤقت وليس إصلاحًا للمشكلة.
- Commit: `eab2d27cb53c1bc1ab9807e729ac4cfc95aed118`.
- التحقق: لم يُنفذ بناء Android أو اختبار جهاز بعد. المطلوب تثبيت نسخة التشخيص، إعادة اختبار الدفعة التي تفقد سطرًا، ثم استخراج سجلات `TBX_CAPTURE` فقط.


## 2026-11-22 — Export Kotlin capture trace
- Persisted temporary `TBX_CAPTURE` events to the app cache so they can be collected without ADB/logcat access.
- Extended the diagnostic COPY action to append the active session's Kotlin capture trace to the existing JavaScript input report.
- Commits: `1c009dd3a2257a1e8cfd0e7ae55d663e23aa7914`, `a9f3b96c99636852a643860cfc0039b7f98c585e`.
- Build and device verification are pending.


## 2026-11-22 — استبدال Regex تنظيف تسلسلات الطرفية بماسح تسلسلي
- استبدال Regex واسع قد يمتد عبر مخرجات لاحقة بماسح حرفي يتعامل منفصلًا مع CSI وOSC وDCS/SOS/PM/APC وتسلسلات تعيين محارف ESC.
- OSC ينتهي عند BEL أو ST؛ أما DCS/SOS/PM/APC فتنتهي عند ST فقط. لا يعتمد المسح على DOT_MATCHES_ALL ولا يعبر إلى تسلسلات لاحقة بحثًا عن نهاية غير مطابقة.
- الحفاظ على تطبيع CRLF/CR وإزالة Backspace بعد تنظيف التحكم.
- Commits: 72a55940a4cfa3fb8a46c7c44794fd465b15c828، ثم تصحيح حرف ST في Kotlin: c10839e3b13d93f7a0365a8c0d8001415adb4543.
- التحقق: مراجعة المصدر بعد التصحيح؛ بناء Android واختبار Kotlin على الجهاز لم ينفذا بعد. الاختبار المطلوب يشمل OSC المنتهي بـ BEL وST، وDCS مع نص بعده، ومخرجات عربية/إنجليزية ودفعة printf المختلطة.

## 2026-11-22 — فصل التقاط مخرجات tmux عن مسار عرض PTY (تنفيذ أولي)
- استبدال تغليف DCS لعلامات OSC 777 بإرسال العلامات داخل تدفق pane نفسه، مع ترقية علامة توافق الالتقاط إلى البروتوكول 3؛ الجلسات الأقدم تظل قابلة للفتح لكن لا تُعرض على أنها تدعم الالتقاط.
- حفظ معرّف pane الأصلي في خيار جلسة tmux، وإعادة ربط الالتقاط إلى معرّف pane نفسه عند الاستعادة بدل الاعتماد على pane النشط أو الفهرس الحالي.
- إضافة FIFO خاص لكل اتصال التقاط، وربط tmux pipe-pane به، وتمرير بايتاته عبر select كإطارات bridge مستقلة من النوع capture.
- فصل Kotlin callbacks: onOutput للعرض فقط وonCapture لتغذية TerminalCommandCapture.
- لا يستبدل التنفيذ pipe-pane موجودًا لا يحمل علامة ملكية Toolbox؛ يفشل برسالة واضحة بدل إيقاف توجيه المستخدم.
- تنظيف pipe/FIFO المملوك عند الإغلاق، وإزالة FIFO قديم مسجل عند إعادة الربط.
- الملفات: termux-local-bridge.py، TermuxPtySession.kt، TerminalActivity.kt، AGENTS.md.
- Commits: 3b54b26، f99cc0a، 6c71bbd، 4c0f1dd، f756a5d، 56f278e، 319f45c.
- الحالة: تنفيذ مصدر أولي فقط. لم يتم تشغيل py_compile أو اختبارات tmux/PTY أو بناء Android أو اختبار جهاز. يلزم التحقق من صياغة Python، ترتيب OSC داخل pipe-pane، استعادة الجلسة، خروج TUI، ودفعات الإخراج الكبيرة قبل اعتبار الإصلاح مكتملًا.
- متابعة تنفيذ: إضافة حماية لتنظيف FIFO/قناة الالتقاط عند أخطاء tmux، وتحديد اتجاه pipe-pane صراحةً كخرج pane فقط. Commit: 5ba607e. ما زال التحقق التنفيذي والبناء واختبار الجهاز معلقًا.
- أضيف اختبار تكامل مستقل scripts/test-termux-local-bridge-capture.py للتحقق من علامات OSC داخل FIFO، مخرجات عربية متعددة الأسطر، خرج seq 1..200، وإعادة ربط الجلسة المحفوظة ثم تنظيفها. Commits إضافية: a767ad3، 7c027e2، 8f87ec1، f5458b5، 3b3ec7d.
- الاختبار لم يُشغّل بعد؛ وجوده لا يعني نجاحه. كما أن اختبار nano/TUI وبناء APK واختبار النسخ من واجهة Android ما زالت مطلوبة.


## 2026-11-22 — تحقق عملي من إصلاح نسخ مخرجات الطرفية
- الفرع: `diagnostic/terminal-copy-capture-20261122`.
- النسخة المثبتة: `Termux-Toolbox-Bridge-Fix.apk`؛ أكد المستخدم اختفاء خطأ «وسائط الأمر غير صالحة أو طويلة جدًا» وعمل الجسر المحلي.
- تحقق المستخدم يدويًا من زر «نسخ المخرجات»: خرج متعدد الأسطر يحوي 30 سطرًا عربيًا/إنجليزيًا بين علامتي بداية ونهاية، ثم جلسة جديدة فيها 10 أسطر، ثم لصق كتلة أوامر متعددة الأسطر؛ جميع النتائج وصلت كاملة ومرتبة وبلا أحرف B زائدة.
- اختبر أيضًا أمرين عاديين منفصلين؛ أرسل المستخدم نتيجتي `SINGLE_COMMAND_ONE` و`SINGLE_COMMAND_TWO` كلًا على حدة، ولم يظهر دليل على اختلاطهما.
- الحالة: اجتازت اختبارات الاستخدام الأساسية التي نفذها المستخدم. لم يُختبر بعد سلوك جلسة محفوظة (لا توجد جلسات محفوظة لدى المستخدم)، ولا يُعلن اكتمال جميع اختبارات الطرفية قبل فحص التفاعلات/الواجهات المتبقية.
- ملاحظة واجهة مطلوبة: المستخدم يطلب إزالة/تقليص شاشة التشخيص لأنها تستهلك مساحة كبيرة وتحجب جزءًا من الطرفية. يجب تحديد المكوّن المقصود من الواجهة قبل حذفه، والحفاظ على أدوات التشخيص غير المرئية للمستخدم أو جعلها اختيارية.


## 2026-11-22 — إزالة لوحة تشخيص الإدخال من مساحة الطرفية
- حدد المستخدم اللوحة المقصودة: مربع عائم أسفل شاشة الطرفية يحتوي على أزرار COPY وCLEAR، وكان يغطي جزءًا من مساحة عرض الطرفية.
- السبب: `setupInputDiagnostics()` في `terminal-app.js` كان ينشئ عنصرًا ثابتًا `position:fixed` بارتفاع يصل إلى 164px، ويضيف مستمعات paste/beforeinput/input/composition لتسجيل بيانات الإدخال.
- أزيلت اللوحة العائمة ومستمعات التسجيل المؤقتة وتحديثاتها من `terminal-app.js`. بقي إرسال بيانات xterm إلى الجسر كما هو.
- أزيل أيضًا جسر Android `copyDiagnosticText` الذي لم يعد له مستدعٍ بعد إزالة اللوحة. لم يُحذف زر «نسخ المخرجات» العادي ولا التقاط مخرجات الأوامر.
- Commits: `a3ac803d7b4cf5ee805cd5ea59829766224f01db` و`693397fe4cb6a52df1b661e58b94e893e3cf215c`.
- الحالة: تعديل المصدر محفوظ على فرع التشخيص؛ لم يُبنَ APK ولم يُختبر على الجهاز بعد. يلزم البناء ثم التأكد من اختفاء اللوحة واتساع الطرفية، مع تجربة النسخ العادي ونسخ دفعة متعددة الأسطر.


## 2026-11-22 — تحقق الهاتف بعد إزالة لوحة التشخيص العائمة
- بنى المستخدم نسخة Debug من commit الواجهة `00ca1e5` ونسخ APK إلى `~/storage/downloads/Termux-Toolbox-Terminal-UI-Fix.apk`؛ الحجم المعروض 1.1 MB.
- أكد المستخدم تثبيت النسخة واختفاء لوحة INPUT DIAGNOSTICS العائمة، مع بقاء زر نسخ مخرجات الأوامر.
- اختبر النسخ من الهاتف: نص عربي/إنجليزي بين COPY_TEST_BEGIN وCOPY_TEST_END؛ 30 سطرًا متتابعًا من COPY_LINE_01 إلى COPY_LINE_30؛ وكتلة متعددة الأسطر بين MULTILINE_BEGIN وMULTILINE_END.
- النتائج المرسلة كاملة ومرتبة، مع سلامة العربية والإنجليزية وعدم فقد البداية أو النهاية. بذلك اجتاز زر نسخ المخرجات اختبارات الهاتف بعد إزالة اللوحة.
- لم يُعد اختبار جلسة tmux محفوظة؛ لا توجد جلسات محفوظة لدى المستخدم حسب التحقق السابق.


## 2026-11-22 — تحقق الهاتف من أدوات Nano
- بُنيت نسخة Debug من commit `09f2e8937dab4940e1d6e083ab13a4ffed22c7f3` وثُبتت على هاتف المستخدم من `Termux-Toolbox-Nano-Updated.apk` (1.2 MB).
- أكد المستخدم ظهور زر «فتح Nano» ومربع إدخال اسم الملف، ثم فتح الملف الحقيقي داخل Termux وظهور شريط أدوات Nano بالكامل.
- أكد المستخدم كتابة نص عربي/إنجليزي، تنفيذ «حفظ (Ctrl+O)» ثم «تأكيد الحفظ»، والخروج بـ Ctrl+X والعودة إلى موجه الأوامر.
- أكد المستخدم أن «إنهاء وضع Nano» يخفي الشريط ويعيد أدوات الطرفية العادية، وأن إعادة فتح الملف أظهرت النص محفوظًا كما هو.
- أكد المستخدم عمل «إخفاء الأدوات» و«إظهار الأدوات» مع بقاء المحرر مفتوحًا.
- الاختبار البرمجي السابق `scripts/test-nano-pty-integration.py` اجتاز على الهاتف: شاشة GNU Nano حقيقية، مطالبة الحفظ، محتوى الملف، والعودة إلى نفس PTY shell.
- الحالة: اجتاز مسار Nano اليدوي الأساسي على الهاتف. لم يُعد اختبار زر نسخ مخرجات الأوامر في هذه النسخة تحديدًا؛ كما أن الاختبار اليدوي لا يغطي جميع تطبيقات TUI الأخرى.


## 2026-11-22 — تحقق أولي من خدمة استمرار الطرفية على الهاتف
- الفرع: `feature/terminal-background-service-20261122`؛ Commit المصدر: `b24661219098d216f565cb2dbbb44a75623f860f`.
- بُني APK بعد إضافة `POST_NOTIFICATIONS` وطلب الإذن وقت التشغيل على Android 13+؛ تسلسل أمر Termux نفّذ Gradle ثم نسخ APK إلى التنزيلات بنجاح.
- أكد المستخدم ظهور طلب الإذن، وضغط «سماح»، وظهور إشعار استمرار الطرفية.
- أكد بقاء التطبيق والجلسة دون انقطاع عند وضعه بالخلفية، ثم بعد قفل الشاشة لمدة دقيقتين.
- النطاق المثبت: اختبار خلفية/قفل شاشة قصير فقط. لا يثبت هذا بعد مقاومة قتل العملية بواسطة النظام أو Xiaomi، ولا يثبت استقلال PTY عن دورة حياة TerminalActivity.


## 2026-11-22 — تحقق الهاتف من استعادة سجل شاشة الطرفية
- النسخة المختبرة: `Termux-Toolbox-Scrollback-Restore.apk`، بُنيت بنجاح من فرع `feature/terminal-background-service-20261122`.
- نفّذ المستخدم `echo SCROLLBACK_RESTORE_TEST_2026`، ثم غادر التطبيق وأعاد فتحه.
- أكد المستخدم ظهور السطر السابق تلقائيًا مرة واحدة فقط؛ لم يتكرر.
- النتيجة: اجتاز اختبار الهاتف الأساسي لاستعادة خرج الجلسة بعد إعادة إنشاء واجهة الطرفية، مع عدم تكرار السطر.
- حدود التحقق: الاختبار يؤكد عينة قصيرة واحدة فقط؛ سجل الخدمة محدود بآخر 256 KiB لكل جلسة، ولا يثبت استعادة غير محدودة أو تطابق حالة الشاشة/التمرير أو مقاومة جميع حالات قتل العملية.


## 2026-11-22 — تنفيذ مصدري أولي للتعافي الآمن من انقطاع الطرفية (غير مختبر)
- أضيف `TransientTerminalSessionStore.kt`: سجل محلي منفصل للجلسات المؤقتة، بحد أقصى أربع سجلات، يحفظ الاسم العشوائي وcwd والاسم الظاهر ووقت الإنشاء وإصدار السجل فقط. لا يحفظ أوامر أو مخرجات أو رموز اتصال.
- رُبط التسجيل بإنشاء الجلسة المؤقتة، ويُزال السجل عند انتهاء الجلسة أو حذفها نهائيًا أو ترقيتها إلى جلسة محفوظة صراحةً.
- أضيف إلى الجسر المحلي إجراء قراءة فقط `list_owned`؛ يفحص علامة tmux `@termux_toolbox=1` ويعيد أسماء الجلسات وcwd، ولا يغير أو يحذف أي جلسة.
- أضيف `TermuxPtySession.listOwnedPersistentSessions` للاتصال المصادق بالجسر، وربطت `TerminalActivity` اكتشاف الجلسات المسجلة بعرض تأكيد استعادة للمستخدم. كل محاولة استعادة تستخدم `restoreOnly=true`.
- استُبعدت الجلسات المحفوظة صراحةً من سجل التعافي المؤقت ومن المطابقة؛ لم يتغير سلوك فتح قائمة الجلسات المحفوظة.
- أضيفت تغطية إلى `scripts/test-tmux-persistence.py` للتحقق من اكتشاف الجلسة الموسومة ورفض جلسة tmux غير موسومة.
- لم يتغير `START_NOT_STICKY`، ولم تُضف أي عملية تنظيف تلقائي.
- **التحقق:** مراجعة مصدرية فقط. لم يُشغّل py_compile أو اختبار الجسر أو Gradle، ولم يُبنَ APK ولم يُجر اختبار هاتف. هذا ليس إنجازًا ميدانيًا ولا يثبت التعافي من قتل العملية.

- أضيفت إعادة إرسال لقطة best-effort من `tmux capture-pane -p -e -S -` عند إعادة الربط، بحد أقصى 256 KiB وقبل خرج PTY الحي. لا تُحفظ اللقطة في سجل دائم ولا تعيد تنفيذ أوامر.


## 2026-11-22 — تشديد أمان سجل التعافي المؤقت (مراجعة مصدرية)
- منع سجل الجلسات المؤقتة من إزاحة أقدم سجل عند إضافة جلسة خامسة؛ تُرفض الإضافة الجديدة مع إبقاء السجلات الموجودة.
- جعل القراءة/الكتابة تفشل بأمان عند JSON تالف أو إصدار/سجل غير معروف، بدل اعتبار السجل فارغًا ثم الكتابة فوقه.
- عند إزالة جلسة من قائمة الجلسات المحفوظة، تُسجل بياناتها أولًا في سجل التعافي المؤقت سواء كانت مفتوحة أم لا؛ إذا فشل التسجيل تبقى في قائمة المحفوظة. وإذا فشل تحديث القائمة يُزال سجل التعافي المضاف حديثًا.
- تحسين تنظيف اختبار tmux ليزيل جلستي الاختبار ذواتي الاسمين العشوائيين حتى إذا فشل إعداد الاختبار بعد إنشاء الجلسة وقبل اكتمال الدالة.
- Commits: `7b44c7d`, `cce2ffd`, `e0f9ec2`، ثم تحديثات التوثيق.
- الحالة: مراجعة وتعديل مصدري على GitHub فقط؛ لم يُشغّل py_compile أو الاختبار التكاملي أو Gradle، ولم يُبنَ APK ولم يُختبر على الهاتف.


## 2026-11-22 — إصلاح اختبار قناة خرج tmux بعد فشل المهلة
- فحص المستخدم نجح في مزامنة المصدر وفحص صياغة Python، لكنه فشل في `test-tmux-persistence.py` أثناء انتظار علامة الأمر الأول.
- سبب عدم اكتمال الاختبار: عميل الاختبار كان ينتظر أحداث `output` فقط، بينما الجسر يفصل خرج PTY المرئي في `output` عن قناة التقاط خرج tmux في `capture`. أصبح الاختبار يجمع القناتين عند انتظار علامات الأوامر، بما يتوافق مع بروتوكول الجسر ومسار التقاط الأوامر في التطبيق.
- Commit: `bb3970c`.
- الحالة: إصلاح harness فقط؛ لم يُعد تشغيل الاختبار بعد، ولا توجد نتيجة نجاح تكاملية حتى الآن. لا Gradle ولا APK ولا اختبار جهاز.


## 2026-11-22 — تشخيص مصدر سجل tmux واستعادة اللقطة
- مراجعة مسار إعادة الربط كشفت أن لقطة capture-pane كانت تستهدف الجلسة (=name) بدل معرف الـ pane الأصلي الذي سجله Toolbox لالتقاط الأوامر. عُدّل الجسر ليقرأ @termux_toolbox_capture_pane ويتحقق من صيغة معرفه ثم يلتقط من الـ pane نفسه؛ لا يختار pane نشطًا بديلًا.
- عُدّل اختبار التكامل ليتأكد أولًا أن علامة الأمر وصلت فعلًا إلى سجل tmux قبل فصل PTY، مع انتظار محدود لمعالجة tmux غير المتزامنة. عند الفشل يطبع معرف pane وحد history-limit ونتيجة/حجم/آخر جزء من اللقطة المباشرة، ثم يقارن ذلك ببيانات replay المستلمة.
- معيار النجاح الأصلي محفوظ: يجب أن تحتوي اللقطة المعادة على FIRST_VALUE_SET. لم يُخفف الاختبار.
- التعديل محفوظ على فرع العمل فقط. بيئة المراجعة الحالية لا تحتوي tmux؛ لذلك لم يُشغّل اختبار التكامل الحقيقي هنا. يلزم اختبار Termux بعد المزامنة. لا Gradle ولا APK ولا اختبار هاتف في هذه المرحلة.


## 2026-11-22 — توحيد هدف فحص سجل tmux في الاختبار
- نتيجة المستخدم أثبتت أن marker موجود في اللقطة المباشرة للـ pane المحفوظ %34، بينما فحص ما قبل الفصل كان يستهدف الجلسة باسمها. هذا الاختلاف جعل الاختبار يرفض الحالة الصحيحة قبل اختبار إعادة الربط.
- عُدّل الفحص المسبق ليقرأ @termux_toolbox_capture_pane ويتحقق من معرّف pane ثم يستخدمه نفسه في capture-pane، مثل الجسر والتشخيص.
- لا تغيير في منطق الجسر أو معيار نجاح replay. لم تُشغّل نسخة الاختبار المعدلة بعد؛ يلزم إعادة اختبار واحد على Termux.


## 2026-11-22 — توسيع اختبار قيد restore_only
- مراجعة Kotlin والجسر أكدت أن الاستعادة تمرر restoreOnly=true إلى bridge، لكن اختبار tmux السابق كان يعيد الاتصال دون تفعيل هذا العلم؛ لذلك لم يكن يثبت قيد عدم إنشاء Shell بديلة.
- أضيفت حالات اختبار صريحة: رفض إعادة ربط جلسة tmux غير مملوكة مع التأكد من بقائها، ورفض جلسة غير موجودة مع التأكد من عدم إنشائها. كما أصبحت إعادة الاتصال الرئيسية في الاختبار تستخدم restore_only=true.
- لم يتغير كود الإنتاج. يلزم تشغيل الاختبار على Termux لإثبات الحالات الجديدة قبل البناء.


## 2026-11-22 — التحقق النهائي قبل بناء نسخة التعافي
- نسخة Termux المحلية نظيفة بعد إزالة آثار Python/Gradle المولدة؛ لم تظهر أسطر من `git status --short`.
- HEAD المحلي الذي أكده المستخدم: `5b0545c91227389953013173c5a8da076c0fc947`.
- نجح `python -m py_compile` للـ bridge واختباري tmux وFIFO.
- نجح اختبار tmux الموسع: `RESTORE_ONLY_REFUSES_UNOWNED_SESSION_OK` و`RESTORE_ONLY_REFUSES_MISSING_SESSION_OK` و`TMUX_SESSION_SURVIVED_PTY_DISCONNECT` و`TOOLBOX_OWNED_SESSION_DISCOVERY_OK` و`TMUX_SHELL_STATE_RESTORED_OK` و`TMUX_SCROLLBACK_REPLAY_OK` و`TMUX_PERSISTENCE_TEST_OK`.
- نجح اختبار FIFO: `TMUX_FIFO_CAPTURE_MULTILINE_UTF8_OK` و`TMUX_FIFO_CAPTURE_LARGE_OUTPUT_OK` و`TMUX_FIFO_CAPTURE_RESTORE_OK` و`TMUX_FIFO_CAPTURE_CLEANUP_OK`.
- نجح `gradle --no-daemon :app:compileDebugKotlin` بنتيجة `BUILD SUCCESSFUL`؛ ظهرت تحذيرات deprecation فقط.
- بصمة APK المثبت تطابق تمامًا ملف `Termux-Toolbox-Scrollback-Restore.apk` الموجود في Downloads: `42ad0cfb13973df600c21b4252024f230441ab8537923ddc912abe39dab8f985`. هذه نسخة سابقة ولا تثبت احتواءها على تغييرات التعافي عند HEAD أعلاه.
- لم يُبنَ APK جديد بعد. لم يُثبت أو يُختبر التعافي من قتل عملية Android؛ تبقى هذه نقطة مراقبة في الاستخدام الطبيعي.
- لا دمج إلى `main` ولا PR.


## 2026-11-23 — إضافة Quick Tools (مصدر أولي، غير مختبر على الهاتف)
- إنشاء فرع مستقل `feature/quick-tools-20261123` انطلاقًا من فرع الطرفية الحالي؛ لم يحدث دمج أو PR.
- إضافة شاشة Quick Tools ومدخلها في MainActivity، مع خيارات تظهر حسب الأداة وزر حفظ النتيجة عبر منتقي ملفات Android.
- إضافة Python runner بأربع أدوات: IPTV checker، Link checker، Format converter، List cleaner. يدعم runner اكتشاف إضافات المستخدم تلقائيًا من ملف Python واحد داخل `tools/user`.
- إضافة ContentProvider خاص غير مُصدّر، بمنح URI مؤقتة لـTermux لنقل الحزمة والمدخلات والنتائج عبر pipes. نص الإدخال لا يوضع في وسائط RUN_COMMAND.
- إضافة تثبيت Offline للحزمة من assets؛ التحقق من manifest وSHA-256، وفك إلى staging، واستبدال builtin مع rollback. مجلد user منفصل ولا يستبدل بالتحديث.
- بيانات IPTV لا تُكتب إلى history أو log أو ملفات مهام؛ الإدخال يمر في الذاكرة، وتُخفى userinfo ومفاتيح password/pass/username/token/auth/key من الروابط المعروضة.
- أضيف `scripts/test-quicktools.py` لاختبار قائمة الأدوات، تنظيف 100 ألف سطر، تحويل M3U إلى JSON، وإخفاء بيانات الدخول.
- تحقق Python محليًا من syntax وتنظيف 100,000 سطر إلى 100 عنصر، وتحويل M3U إلى JSON، واكتشاف plugin تجريبي. هذه اختبارات منطق Python فقط.
- **غير متحقق بعد:** Gradle build، تثبيت APK، توفر `/system/bin/content` على جهاز Termux، منح URI الفعلي، نقل المدخلات/النتائج عبر Provider، وفحص الشبكة/التصدير على الهاتف. لا يُعلن اكتمال الميزة قبل هذه الاختبارات.
- لم تُعدّل الطرفية أو خدمة استمرارها أو الجسر المحلي.

## 2026-11-23 — Quick Tools: plugin architecture and isolated bundle

- أضيفت شاشة Quick Tools وربطها بالصفحة الرئيسية دون تعديل الطرفية أو الجسر المحلي أو خدمة استمرار الطرفية.
- أضيف ContentProvider خاص لنقل الحزمة والمدخلات والنتائج عبر URIs عشوائية قصيرة العمر وممنوحة لحزمة Termux فقط.
- أضيف Installer يتحقق من قائمة ملفات الحزمة وSHA-256، ويستبدل `tools/builtin` ذريًا مع إبقاء `tools/user` كما هو.
- فُصلت الأدوات الأربع إلى ملفات Python مستقلة: IPTV checker وLink checker وFormat converter وList cleaner. محرك التشغيل يكتشف الإضافات ولا يحتوي منطق الأدوات المدمجة.
- أضيفت اختبارات regression غير متصلة بالشبكة لفحص manifest وregistry وتنظيف 100 ألف سطر وتحويل M3U إلى JSON وإخفاء بيانات IPTV.
- تم التحقق من صياغة النسخ المطابقة من وحدات Python وتشغيل الحالات الأساسية محليًا في بيئة التحليل؛ هذا ليس تشغيلًا على ملفات Termux الفعلية ولا اختبارًا على الهاتف.
- لم يُنفذ Gradle build، ولم يُختبر ContentProvider أو `content read/write` على الجهاز. لا يوجد APK نهائي بعد.
- الفرع: `feature/quick-tools-20261123`.
- الخطوة التالية: مزامنة الفرع في Termux، تشغيل `py_compile` واختبار Quick Tools، ثم Gradle build واختبار نقل Provider على الهاتف. لا تُعلن الميزة مكتملة قبل نجاح هذه الخطوات.


## 2026-11-23 — Quick Tools source audit corrections
- تدقيق واجهات Kotlin أكد أن `TermuxCommandClient.execute(TermuxCommand, callback)` والأنواع المستخدمة موجودة بالفعل؛ لا حاجة إلى تغيير بوابة RUN_COMMAND.
- إصلاح استيفاء متغيرات Kotlin داخل نص Installer: أصبحت مسارات الأرشيف وURI وجهة التثبيت قيمًا ثابتة موثوقة داخل الأمر بدل مراجع Shell غير المعرفة.
- إصلاح خطأ نقل النتائج: أصبح runner يعيد exit code صفريًا بعد إرسال نتيجة JSON حتى لا يؤدي فشل أداة منظم إلى قطع pipeline وفقد النتيجة.
- إصلاح فحص regression الذي كان يتعامل مع كائن JSON كما لو كان CompletedProcess، وتصحيح بيانات newline وإضافة اختبار إخفاء بيانات الاعتماد في Link Checker.
- تشديد إخفاء الروابط في Link Checker لإزالة userinfo والمسار والاستعلام وfragment من المخرجات.
- تحديث SHA-256 للملفات المعدلة في manifest. لم يُشغّل Python أو Gradle على Termux بعد؛ هذه إصلاحات مصدرية فقط وليست إثبات بناء أو نقل Provider.


## 2026-11-23 — M3U converter correction (source changes, pending validation)
- استبدل محلل M3U الذي كان يفقد بيانات القناة بمحلل يحتفظ بنص EXTINF الأصلي وخصائصه والتوجيهات السابقة/اللاحقة للقناة وترتيبها، مع حفظ ترويسة القائمة والتوجيهات الختامية.
- أضيف تصدير M3U مع دعم بيانات JSON/CSV ذات الحقول المعروفة، والتحقق من وجود رابط لكل قناة ومنع حقن أسطر جديدة في بيانات EXTINF/URL.
- أصبح M3U الخيار الافتراضي في محرك Quick Tools والواجهة، مع إبقاء JSON/CSV/TXT.
- أضيفت حالات regression للتحويل ذهابًا وإيابًا، وحفظ الخصائص العربية وgroup-title وtvg-* والتوجيهات، والتحويل من CSV/JSON، والتحقق من السجلات غير المكتملة وحقن الأسطر.
- تم تحديث SHA-256 في manifest إلى إصدار الحزمة 3.
- **غير متحقق بعد:** لم تُشغّل اختبارات Python الجديدة ولا Gradle build بعد هذه التغييرات. لا تعتمد على APK السابق؛ يجب تشغيل الاختبارات ومراجعة الأخطاء أولًا.
- **الواجهة والإدارة المطلوبة في متابعة التعديل:** لم تُنفذ بعد. الاتجاه المعتمد هو شاشة مكتبة بشبكة بطاقات وبحث وتصنيفات، ثم شاشة مستقلة لكل أداة. إدارة الإضافات ستكون من بطاقة الأداة: نسخ الكود، إضافة/استبدال يدوي مع نسخة احتياطية وفحص صياغة/metadata، وتعطيل/حذف الإضافات مع إبقاء الأصل المدمج قابلًا للاستعادة. يجب الحفاظ على مسار tools/user الحالي.

## 2026-11-23 — Quick Tools library and manual plugin management (source changes, validation pending)
- أضيفت شاشة مكتبة أدوات ببطاقات، بحث نصي، وتصنيفات، مع شاشة مستقلة لكل أداة.
- أضيف مدير إضافات Python منفصل: فحص syntax وmetadata الأساسية، حفظ ذري، نسخة احتياطية قبل الاستبدال، تعطيل/تفعيل، حذف، واستعادة آخر نسخة احتياطية.
- بقيت الأدوات المدمجة محمية من الاستبدال والحذف والتعطيل؛ الإضافات اليدوية محفوظة في tools/user، وملفات builtin لا تستبدلها.
- أضيف عرض الإضافات المعطلة في قائمة الأدوات حتى يمكن إعادة تفعيلها.
- أضيف tool_manager.py إلى حزمة النقل offline وmanifest version 4، وتم تحديث بوابة الإصدار في Installer وActivity.
- أضيفت اختبارات دورة حياة الإضافة، بما فيها الحفظ والاستبدال والنسخ الاحتياطي والاستعادة والتعطيل وإعادة التفعيل وحذف إضافة معطلة واستعادتها ومنع حذف أداة أصلية.
- تنبيه أمني: فحص Python هنا فحص صياغة وبيانات وصفية فقط، وليس sandbox؛ كود الإضافة يعمل بصلاحيات مستخدم Termux، لذلك يجب تشغيل كود موثوق فقط.
- غير متحقق بعد: لم تُشغّل اختبارات Python ولا Gradle compile/build، ولم تُختبر واجهة البطاقات أو عمليات URI/Termux على الهاتف. لا تستخدم APK السابق.
## 2026-11-23 — Quick Tools source review checkpoint
- تحويل شاشة المكتبة إلى GridLayout بعمودين، مع بحث وتصنيفات؛ لكل أداة شاشة تشغيل مستقلة.
- إصلاح عرض الأدوات المعطلة في المكتبة ومنع تشغيلها، مع إبقاء إجراء التفعيل متاحًا من الإدارة.
- قُيّدت أسماء ملفات الإضافات قبل استخدامها في أوامر القراءة، وأضيف تحذير واضح بأن فحص syntax/metadata ليس sandbox.
- تمت مراجعة اتساق الحزمة: manifest version 4، Installer version 4، Activity install version 4، ووجود tool_manager.py في Provider ZIP. جميع ملفات Python الستة مدرجة في manifest.
- تم التحقق حسابيًا من تطابق SHA-256 لكل أصل Python مع manifest بعد آخر تحديث.
- لم يتم تشغيل Python regression أو Kotlin/Gradle compile؛ التحقق البرمجي على Termux ما زال إلزاميًا قبل APK.

## 2026-11-23 — Quick Tools Kotlin compile correction
- أصلح خطأ ترجمة `QuickToolsActivity`: استبدال تعيين `singleLine` كخاصية باستدعاء `setSingleLine(true)` على `EditText` في حقل البحث.
- هذا تصحيح توافق Kotlin/Android API محدود؛ لا يغيّر سلوك الأدوات أو نقل البيانات.
- يلزم إعادة تشغيل `:app:compileDebugKotlin` ثم بناء APK على Termux؛ لم يُثبت نجاح البناء بعد.


## 2026-11-23 — إصلاح بيئة أمر Android content في Quick Tools
- سبب الفشل: أوامر `/system/bin/content` تُشغّل `app_process` كأمر تابع، بينما PATH الذي يصل إلى أوامر RUN_COMMAND لا يضمن وجود `/system/bin`؛ لذلك فشل قبل قراءة ZIP من ContentProvider.
- التعديل المحدود: تصدير `PATH=/system/bin:$PATH` داخل أوامر Installer ونقل مدخلات الإضافات وتشغيل الأدوات، دون تعديل TermuxCommandClient أو الطرفية أو الجسر.
- بقيت آلية URI grants والتحقق من SHA-256 كما هي.
- لم يُثبت الإصلاح على الجهاز بعد؛ يلزم بناء APK ثم إعادة اختبار تثبيت الحزمة على Termux.


## 2026-11-23 — تصحيح Kotlin interpolation في PATH
- فشل compileDebugKotlin بعد إصلاح PATH لأن `$PATH` كُتب داخل Kotlin strings دون escaping، ففسره Kotlin كمرجع متغير غير معرّف.
- تم تهريب علامة الدولار في نصوص Kotlin (`\$PATH`) بحيث يصل `$PATH` حرفيًا إلى shell، مع الإبقاء على توسعة متغيرات Kotlin المقصودة مثل `transfer.id` وURI.
- هذا تصحيح صياغة Kotlin فقط؛ لم يُبنَ APK بعد.

## 2026-11-23 — استبدال نقل Quick Tools بعد رفض ContentProvider
- سبب العطل المؤكد من مخرجات الهاتف: أوامر `/system/bin/content read/write` التي ينفذها Termux تحتاج `ACCESS_CONTENT_PROVIDERS_EXTERNALLY`، ولا يمنحها Android لتطبيق Termux. المشكلة كانت في قناة النقل، لذلك كانت ستؤثر على فحص IPTV والروابط وإدارة الإضافات وتثبيت الحزمة.
- أضيف `QuickToolsSocketTransfer.kt`: اتصال TCP أحادي الاستخدام مربوط حصريًا بـ`127.0.0.1`، بمنفذ مؤقت ورمز عشوائي 256-bit، وتأطير بطول محدد وحدود قصوى للمدخلات والنتائج، مع إغلاق وتنظيف بعد العملية.
- أضيف `QuickToolsBundleArchive.kt` لبناء ZIP من أصول APK. أصبح Installer يرسل الحزمة عبر قناة loopback ويتحقق من manifest وSHA-256 قبل استبدال `tools/builtin` مع إبقاء `tools/user`.
- تم تحويل تشغيل الأدوات وتمرير كود مدير الإضافات من ContentProvider إلى socket/stdin/stdout. معاملات RUN_COMMAND لا تحمل مدخل المستخدم أو روابط IPTV؛ تحتوي فقط على عنوان loopback ورمز جلسة عشوائي وأمر Python.
- أزيل Provider من AndroidManifest وحُذف ملف `QuickToolsBundleProvider.kt`. لم تُمس ملفات الطرفية أو الجسر المحلي.
- تحقق ساكن في بيئة المراجعة: اجتاز نص عميل Python ونص Installer اختبار syntax؛ نجح اختبار loopback end-to-end لمدخل UTF-8 ومخرجي stdout/stderr؛ نجح اختبار تثبيت ZIP تجريبي مع التحقق من hash والحفاظ على ملف موجود داخل `tools/user`.
- **المتبقي:** لم يُشغّل Gradle بعد هذه التغييرات ولم يُختبر اتصال Termux الحقيقي على الهاتف. نتيجة `BUILD SUCCESSFUL` التي أرسلها المستخدم كانت للبناء السابق قبل هذا التعديل، ولا تثبت هذا الإصلاح. يلزم py_compile واختبار Quick Tools ثم assembleDebug على Termux، وبعد تثبيت APK اختبار فحص رابط IPTV ورابط عادي ثم حفظ نتيجة.

### مراجعة إضافية لقناة socket
- تأكدت أن أوامر Python الفرعية تُنفذ عبر مسار مفسّر Termux الكامل، وليس بمحاولة تنفيذ ملفات `.py` مباشرة.
- حُصرت محاولات المصادقة غير الصحيحة في ثلاث محاولات، مع مهلة قصيرة لرمز المصادقة، لمنع اتصال محلي غير موثّق من استهلاك القناة بسهولة.
- اجتاز Python installer syntax واختبار تثبيت ZIP تجريبي مع الحفاظ على محتوى `tools/user` بعد إضافة فحص مسار builtin. اجتاز اختبار المحاكاة نقل UTF-8 واستقبال stdout/stderr.
- لا يزال Gradle وAndroid/Termux device test معلقين؛ لا تُعتبر المشكلة محلولة نهائيًا قبل اختباره على الجهاز.


## 2026-11-23 — Quick Tools: إضافات Python حرة ومدخلات الملفات والنتائج
- أزيل شرط القالب من مدير إضافات المستخدم: يحفظ كود Python كما أُرسل، ويتحقق من الصياغة فقط، ويولّد المعرّف من التطبيق ويحفظ الاسم والوصف والأيقونة والتصنيف في ملف metadata جانبي. بقيت ملفات الإضافات القديمة ذات TOOL_ID/run(raw, options) متوافقة.
- أعيد بناء مشغّل Quick Tools ليتعامل مع دالة run() اختيارية دون اشتراط TOOL_ID، ويكيف استدعاء run() ذي صفر/وسيط/وسيطين، ويلتقط stdout/stderr. عندما لا توجد run() يشغّل السكربت كبرنامج Python عادي، ويغذي input()/stdin ويرجع print()/stdout.
- أضيف تكييف تلقائي لملفات الإدخال: يمر محتوى الملفات إلى أدوات النصوص، وينشئ نسخًا مؤقتة داخل Termux فقط للسكربتات التي تقرأ sys.argv/argparse، ثم يحذف مجلد العمل المؤقت بعد التنفيذ. لا تُكتب الملفات الأصلية ولا يمر محتواها في معاملات RUN_COMMAND؛ النقل عبر socket الأحادي المصادق.
- حُدثت واجهة Quick Tools: زر «لصق وإضافة»، حقول بيانات منفصلة، فتح قائمة إدارة الإضافات بالضغط المطول على البطاقة، تعديل/استبدال من الحافظة/نسخ/مشاركة/تكرار/تعطيل/تفعيل/استعادة/حذف مع نسخة احتياطية وتراجع بعد الحذف. الأدوات المدمجة محمية من التعديل والحذف ويمكن إنشاء نسخة منها.
- أضيف منتقي Android متعدد الملفات، عرض الأسماء والأحجام، إزالة الملفات، قراءة الملفات على خيط خلفي، حد إجمالي 22 MiB، دعم UTF-8 وUTF-16 BOM وWindows-1256، ورسائل عربية للملفات الثنائية أو الترميز غير المدعوم. المخرجات الطويلة تبقى كاملة في الذاكرة للنسخ والحفظ مع اختصار العرض فقط، وأضيف نسخ المخرجات/الملخص وتحديد النص مع Toast.
- تمت مزامنة نسخة الحزمة إلى الإصدار 5، وتحديث installer وActivity وmanifest hashes. أضيف اختبار مصدر لقبول السكربت العادي كما هو، وrun() دون بيانات القالب، والسكربتات التي تستقبل مسارات الملفات مع التأكد من حذف النسخة المؤقتة، واختبار التوافق مع الإضافة القديمة ومنظف 100 ألف سطر.
- تحديث AGENTS.md وSESSION_HANDOFF.md لهذا التصميم.
- **حالة التحقق:** التغييرات على الفرع فقط. لم يُشغّل py_compile أو scripts/test-quicktools.py بعد التعديلات الجديدة، ولم يُنفذ Gradle أو تثبيت/تجربة Android. لا يُعتبر التغيير مكتملًا حتى اجتياز اختبارات Termux ثم البناء وتجربة الهاتف. حد الرفع الحالي 22 MiB، وقراءة الملفات تُنفذ في خيط خلفي مع مؤشر انشغال غير محدد النسبة.


### إضافة تثبيت المكتبات الناقصة — 2026-11-23
- مشغّل Python يلتقط اسم الوحدة من ModuleNotFoundError في السكربتات المستقلة أو إضافات run القديمة ويعيده كحقل missing_module.
- واجهة Android تعرض حوار موافقة لتثبيت حزمة pip المقابلة، ويستطيع المستخدم تعديل اسم حزمة التوزيع إذا اختلف عن اسم import. التنفيذ عبر socket وargv منفصل مع مهلة 5 دقائق، ولا يحصل تثبيت تلقائي بلا موافقة.
- أضيف اختبار مصدر يتأكد من اكتشاف اسم وحدة غير موجودة، واختبار ساكن للتحقق من وجود واجهة التثبيت.
- هذه الميزة أيضًا لم تُختبر على Termux؛ يلزم تنفيذ py_compile والاختبارات قبل البناء.


### مراجعة نهائية قبل اختبار Termux — 2026-11-23
- أضيفت إزالة كل ملف محدد على حدة من شاشة الأداة، مع إبقاء الملف الأصلي خارج عملية الكتابة، ومسح مخازن bytes المؤقتة بعد التطبيع.
- نجاح الأداة فقط يمسح الملفات المختارة؛ عند الفشل تبقى الملفات محددة لإعادة المحاولة.
- حسّن كشف السكربتات المعتمدة على المسارات ليشمل `sys.argv` و`from sys import argv` و`argparse` مع استمرار تمرير stdin للسكربتات التي تستخدم `input()`.
- أضيف إلى الاختبار ملف M3U/TXT افتراضي مكون من 100 ألف سطر يمر عبر envelope الملفات، مع فحص أن مسار الملف المؤقت يُحذف بعد انتهاء أداة المسارات. كما أضيف فحص كشف مكتبة مفقودة.
- أعيد التحقق من SHA-256 لجميع ملفات حزمة الإصدار 5 مقابل manifest؛ جميع الستة متطابقة. ما زال الاختبار الديناميكي الفعلي وGradle واختبار الجهاز بانتظار Termux.


### دعم المسارات للإضافات القديمة — 2026-11-23
- إضافة AST heuristic لتحديد إضافات run القديمة التي تفحص المسارات (os.path.exists/isfile/isdir/getsize، pathlib Path methods، وopen على وسيط إدخال معروف). عند رفع ملف تمرر النسخة المؤقتة كـ raw؛ وعند رفع عدة ملفات تُشغّل الإضافة مرة لكل ملف مع تجميع النتائج وعناوينها. أدوات النصوص تظل تستلم النص المجمع.
- أضيف regression test لإضافة legacy path-aware بدون قالب، مع ملف واحد وملفين، والتحقق من اختفاء المسارات المؤقتة بعد رجوع التنفيذ.


### 2026-11-23 — Quick Tools per-plugin settings (implementation in progress)
- Started bundle v6: plugin settings schemas, dynamic setting discovery, per-plugin settings persistence and stdin transport; no global checker settings are passed through command arguments.
- Built-ins declare their own schemas; user plugins can define schemas in sidecar metadata through the plugin metadata editor. Python regression and Android build still pending.


## 2026-11-23 — Python adaptation engine v7 (source implementation; validation pending)
- أضيف تحليل AST لتكييف نسخة التشغيل دون المساس بملف الإضافة الأصلي: استبدال روابط ثابتة داخل متغيرات URL/Link/Page/Watch/Video/Stream/Source/Target المعروفة، وتمرير الرابط إلى خيارات/وسائط argparse المعروفة أو sys.argv[1].
- أضيف دعم استبدال رابط وحيد داخل استدعاء تنقل/شبكة شائع مثل get/post/request/urlopen/goto/open عندما يكون الرابط الخارجي واضحًا. تُستثنى متغيرات base/api/endpoint/host/origin/referer لتقليل الاستبدال الخاطئ.
- يستمر تمرير الرابط إلى stdin ليعمل مع input()، ويُتاح عبر QUICKTOOLS_INPUT_URL للسكربتات التي تقرأ متغيرات البيئة.
- تثبيت المكتبات الناقصة أصبح بموافقة المستخدم داخل مجلد خاص بكل إضافة عبر pip --target، مع خريطة أسماء شائعة بين import وPyPI، والاحتفاظ بمدخلات التشغيل وإعادة المحاولة تلقائيًا بعد نجاح التثبيت.
- أضيفت اختبارات مصدر وتكامل غير متصلة بالشبكة لروابط المتغيرات الثابتة، argparse، استدعاء get، وعدم استبدال base_url، إضافة إلى فحص مسار الاعتماديات المنفصل. تمت مزامنة manifest/Installer/Activity إلى الإصدار 7.
- **غير متحقق بعد:** لم تُشغّل اختبارات Python على Termux ولم يُبنَ APK v7 ولم تُختبر عمليات تثبيت المكتبات أو تكييف الأكواد الفعلية على الهاتف. لا تعتبر الميزة مكتملة قبل نتائج Termux.

- مراجعة خصوصية إضافية: نسخة السكربت المكيّفة تُكتب فقط داخل TemporaryDirectory وتُحذف عند انتهاء التشغيل؛ لم يعد الكود المكيّف أو الرابط الخارجي يُمرر ضمن معاملات RUN_COMMAND. يبقى الإدخال عبر socket/stdin، ويصل الرابط إلى child process عبر stdin/متغير بيئة/وسيط داخلي مؤقت.
