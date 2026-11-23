# Session Handoff

## آخر تحديث
2026-11-22 — نجاح اختبار استعادة سجل شاشة الطرفية على الهاتف

## ما تم
- إصلاح نسخ مخرجات الأوامر والتحقق من العربية والإنجليزية والمخرجات متعددة الأسطر على الهاتف.
- إزالة لوحة التشخيص العائمة مع الحفاظ على زر نسخ المخرجات.
- إضافة أدوات Nano والتحقق من فتح الملف الحقيقي والكتابة والحفظ والخروج وإظهار/إخفاء الأدوات.
- إضافة Foreground Service باسم «استمرار الطرفية» مع إذن `POST_NOTIFICATIONS` وطلبه وقت التشغيل على Android 13+.
- أكد المستخدم ظهور إشعار استمرار الطرفية، وبقاء التطبيق والجلسة عند الخلفية وقفل الشاشة لمدة دقيقتين.
- خدمة الخلفية تملك اتصالات PTY والتقاط المخرجات، وواجهة الطرفية تعيد الاتصال بالجلسات الموجودة بدل إنشاء جلسة جديدة.
- أكد المستخدم بقاء نفس shell بعد إعادة فتح الواجهة؛ قيمة `$` بقيت `5250`.
- أضيف سجل خرج محدود لكل جلسة (آخر 256 KiB) مع أرقام تسلسلية، وإعادة تشغيل snapshot داخل xterm عند إعادة إنشاء الواجهة، مع تجاهل الإطارات الأقدم/المكررة.

## التحقق على الهاتف
- الفرع: `feature/terminal-background-service-20261122`.
- بُني APK باسم `Termux-Toolbox-Scrollback-Restore.apk` بنجاح.
- نفّذ المستخدم `echo SCROLLBACK_RESTORE_TEST_2026`، ثم غادر التطبيق وأعاد فتحه.
- أكد ظهور السطر السابق تلقائيًا مرة واحدة فقط، دون تكرار.
- النتيجة: اجتاز الاختبار الأساسي لاستعادة خرج سابق بعد إعادة إنشاء واجهة الطرفية.

## حالة Git
- لا دمج إلى main ولا PR دون موافقة صريحة.
- تم توثيق نتيجة اختبار الهاتف في `WORK_LOG.md`.
- يلزم إنشاء checkpoint بعد تحديث هذا الملف، مع عدم الادعاء بأن سكربت checkpoint المحلي شُغّل عن بُعد.

## الخطوة التالية
- مواصلة الاستخدام الطبيعي ومراقبة الخدمة؛ لا حاجة لاختبار خلفية طويل إضافي الآن.
- عند ظهور مشكلة فعلية، اجمع وصفًا محددًا ثم افحص المصدر قبل طلب بناء جديد.

## حدود معروفة
- الاستعادة محدودة بآخر 256 KiB لكل جلسة؛ ليست سجلًا غير محدودًا ولا تضمن استعادة موضع التمرير أو حالة الشاشة المطابقة تمامًا عند اقتطاع الخرج أو بدء الاستعادة من منتصف تسلسل تحكم.
- اختبار الهاتف الحالي عينة قصيرة واحدة؛ لا يثبت مقاومة كل حالات قتل العملية بواسطة Android أو Xiaomi.


## التعافي من انقطاع التطبيق — حالة المصدر
- أضيف `TransientTerminalSessionStore.kt` لتسجيل بيانات الجلسات المؤقتة فقط (الاسم العشوائي، cwd، label، timestamp، version)، بحد أقصى أربع سجلات وبكتابة متزامنة.
- أضيف إجراء bridge للقراءة فقط `list_owned`، ولا يعيد إلا جلسات tmux ذات علامة الملكية `@termux_toolbox=1` وأسماء Toolbox الصالحة.
- أضيف `TermuxPtySession.listOwnedPersistentSessions` للتحقق عبر الجسر المصادق.
- عند خلو خدمة الخلفية، يطابق التطبيق السجل المحلي مع الجلسات التي أكد الجسر ملكيتها، ثم يعرض تأكيدًا للمستخدم. الاستعادة تستخدم `restoreOnly=true`.
- الجلسات المحفوظة صراحةً مستبعدة من اقتراحات الاستعادة المؤقتة. لا يوجد حذف تلقائي لأي جلسة عند فشل الفحص أو الاستعادة.
- بقي `START_NOT_STICKY` كما هو.
- مراجعة إضافية كشفت خطر إزاحة سجل جلسة قديمة عند امتلاء سجل التعافي؛ عُدّل السجل لرفض جلسة خامسة مميزة، ولرفض الكتابة عند تلف البيانات بدل محوها. كما أصبح حذف اسم جلسة محفوظة من القائمة يسجلها أولًا كجلسة مؤقتة قابلة للتعافي (حتى إن لم تكن مفتوحة حاليًا)، ولا يتم الحذف إذا تعذر التسجيل.
- أضيف تحقق تكاملي في `scripts/test-tmux-persistence.py` لاكتشاف الجلسة المملوكة واستبعاد جلسة tmux غير موسومة.
- **الحالة:** تغييرات مصدرية على فرع العمل فقط؛ لم يُشغّل `py_compile` أو Gradle، ولم يُبنَ APK ولم تُختبر الميزة على الهاتف.

## الخطوة التالية
- إكمال مراجعة المصدر والاختبارات الساكنة، ثم مطابقة نسخة GitHub مع نسخة Termux المحلية قبل البناء الوحيد.
- بعد البناء، يجرى فحص واحد للواجهة والأزرار. يظل التعافي من قتل العملية تحت المراقبة في الاستخدام اليومي، ولا يُعلن نجاحه قبل ملاحظته فعليًا.

- أضيفت لقطة best-effort من سجل tmux عبر `capture-pane -p -e -S -` عند إعادة الربط؛ تُرسل قبل خرج PTY الحي وتُحد بآخر 256 KiB. لا تضمن استعادة موضع المؤشر أو أوضاع الطرفية أو كل السجل.


### متابعة اختبار التعافي — 2026-11-22
- مزامنة المستخدم وصلت إلى `5e5d70c` وفحص `py_compile` نجح.
- اختبار tmux انتهى بـ `TimeoutError: bridge response timeout` عند انتظار علامة الأمر الأول.
- مراجعة الاختبار أوضحت أن `Client.output_until` كان يتجاهل أحداث `capture` الصادرة من قناة tmux pipe-pane، رغم أن التطبيق يستهلكها منفصلة عن أحداث `output`. عُدّل الاختبار لاحتساب القناتين عند انتظار علامات الخرج.
- الإصلاح في commit `bb3970ce0658a7ab2d549b5e23f8ff969d514b3d`، ولم يُختبر بعد. يجب مزامنته وإعادة الاختبار قبل أي بناء.


### متابعة التشخيص — 2026-11-22
- آخر HEAD قبل التشخيص: d9e93ae3b0a29d59822fac42e2e50003e11ed74e.
- مراجعة الجسر وجدت أن لقطة الاستعادة كانت تستهدف الجلسة بدل pane ID المحفوظ من Toolbox. أصبح الالتقاط يستهدف pane ID المسجل بعد التحقق من صيغته.
- أضيف إلى اختبار tmux فحص مباشر لسجل pane قبل فصل PTY، مع انتظار قصير لانتقال الخرج من pipe-pane إلى tmux، وطباعة تشخيصات مفيدة عند الفشل (pane ID، history-limit، exit code، حجم وآخر محتوى اللقطة المباشرة والمستلمة).
- لم يُشغّل اختبار tmux بعد هذا التعديل؛ بيئة المراجعة لا تحتوي tmux. يجب أن يثبت اختبار Termux أن اللقطة المباشرة تحتوي العلامة وأن replay يعيدها قبل أي بناء.


### تصحيح هدف فحص الاختبار — 2026-11-22
- أثبتت مخرجات المستخدم أن اللقطة المباشرة من pane المحفوظ %34 تحتوي FIRST_VALUE_SET، بينما فحص ما قبل الفصل كان يستهدف =session. هذا كان عدم اتساق في test harness.
- أصبح الفحص المسبق يستخرج معرف pane المسجل ويتحقق من صيغته ثم يلتقط من المعرف نفسه. لم يتغير شرط نجاح replay ولا منطق الجسر.
- يلزم إعادة تشغيل الاختبار بعد المزامنة؛ لم يُثبت replay بعد.


### تغطية restore_only — 2026-11-22
- المراجعة أكدت أن Kotlin يرسل restore_only=true عند استعادة الجلسة، لكن اختبار tmux السابق لم يكن يمرر هذا العلم عند إعادة الاتصال.
- أضيفت تغطية لرفض الجلسات غير المملوكة والمفقودة، مع التأكد من أن الجلسة الخارجية تبقى موجودة وأن جلسة بديلة لا تُنشأ. وأصبح مسار إعادة الاتصال الأساسي يستخدم restore_only=true.
- لم يتغير كود الإنتاج؛ الاختبار المعدل لم يُشغّل بعد.


## 2026-11-22 — حالة التحقق قبل APK النهائي
- مزامنة Termux المحلية نظيفة وأكد المستخدم HEAD: `5b0545c91227389953013173c5a8da076c0fc947`.
- py_compile واختبارا tmux وFIFO نجحت جميعها. اختبار tmux أثبت رفض restore-only للجلسات غير المملوكة والمفقودة، وإعادة ربط الجلسة المملوكة واستعادة حالة shell ولقطة scrollback. اختبار FIFO أثبت multiline UTF-8 والمخرجات الكبيرة وإعادة الالتقاط والتنظيف.
- `gradle --no-daemon :app:compileDebugKotlin` نجح؛ تحذيرات deprecated فقط.
- APK المثبت مطابق ببصمة SHA-256 لملف `Termux-Toolbox-Scrollback-Restore.apk` القديم، وليس دليلًا على تثبيت تغييرات التعافي الحالية.
- الخطوة التالية: بناء APK نهائي واحد من HEAD المتحقق، نسخه إلى Downloads باسم جديد، ثم فحص الحجم والبصمة. بعد التثبيت يقتصر الفحص اليدوي على الوظائف الأساسية والواجهة؛ لا يُدّعى إثبات process-death recovery قبل ملاحظته في الاستخدام الفعلي.
- لم يُجرِ دمج أو PR، ولم يُشغّل checkpoint script محليًا عن بُعد.


## Quick Tools — متابعة التنفيذ
- الفرع الحالي: `feature/quick-tools-20261123`.
- تمت إضافة شاشة مستقلة، Provider لنقل bundle/input/output عبر URI grants، Installer Offline، وPython runner للأدوات الأربع.
- الحزمة الحالية: `app/src/main/assets/quicktools/manifest.json` و`quicktools.py`. بصمة SHA-256 في manifest ومتحقق منها مقابل محتوى الملف: `aa50ac71c331fc229389ab0b7ae8abd764fd73e92c0fccedb6380cc3ed8fbb1d`.
- مجلدات Termux: `~/.local/share/termux-toolbox/quick-tools/tools/builtin` و`tools/user`. التحديث لا يلمس إضافات المستخدم.
- اختبار Python المحلي نجح لمنظف 100k سطر، وتحويل M3U/JSON، واكتشاف plugin، وإخفاء بيانات الدخول. يوجد اختبار تكراري في `scripts/test-quicktools.py`.
- **الخطوة التالية المطلوبة:** مزامنة هذا الفرع على Termux، تشغيل `python scripts/test-quicktools.py`، ثم `gradle --no-daemon :app:assembleDebug`. لا تثبّت APK قبل نجاح البناء. بعد ذلك اختبر أولًا تثبيت الحزمة وظهور الأدوات، ثم تشغيل List Cleaner على ملف صغير، ثم نقل نتيجة وحفظها. لا تختبر قتل Termux.
- **حالة غير مثبتة:** لم يُجر بناء Gradle أو اختبار جهاز لهذه التغييرات بعد. لم يثبت بعد عمل URI grant و`/system/bin/content read/write` على Termux. إذا فشل اختبار Provider، أوقف التوسع في الميزات وأصلح النقل أولًا.
- لا توجد متابعة مهام أو خدمة خلفية جديدة؛ التشغيل مباشر فقط. لا تغييرات على TerminalActivity أو KeepAlive أو الجسر المحلي.

## 2026-11-23 — Quick Tools handoff

- فرع العمل الحالي: `feature/quick-tools-20261123`.
- تمت إضافة شاشة `QuickToolsActivity` وربطها من `MainActivity`.
- الملفات الجديدة الأساسية: `QuickToolsBundleProvider.kt`, `QuickToolsInstaller.kt`, `QuickToolsActivity.kt`, وأصول Python في `app/src/main/assets/quicktools/`.
- محرك Python `quicktools.py` يكتشف الوحدات المدمجة والإضافات التي يضعها المستخدم في `~/.local/share/termux-toolbox/quick-tools/tools/user/`.
- ملفات الأدوات المدمجة المستقلة: `iptv_checker.py`, `link_checker.py`, `format_converter.py`, `list_cleaner.py`.
- الحزمة إصدار 2، وملف manifest يحوي SHA-256 لكل وحدة. Installer يستبدل مجلد builtin فقط ولا يلمس مجلد user.
- مدخلات ونتائج الأداة تنتقل عبر Provider؛ لا توضع بيانات IPTV في RUN_COMMAND arguments. تُمسح خانة الإدخال فور بدء التنفيذ، ويُزال مخزن النقل المؤقت بعد فتحه.
- لم يجرِ بعد Gradle build أو اختبار Android/Termux. فحص ContentProvider transfer على الجهاز لا يزال شرطًا قبل الاعتماد.
- اختبار regression: `scripts/test-quicktools.py` (يجب تشغيله على نسخة المصدر المتزامنة في Termux).
- أمر التحقق المقترح بعد مزامنة الفرع:
  `python -m py_compile app/src/main/assets/quicktools/*.py scripts/test-quicktools.py && python scripts/test-quicktools.py`
- ثم نفّذ `gradle assembleDebug`، ولا تتابع إلى تثبيت APK إذا فشل البناء.
- لا تغيّر `TerminalActivity`, `TerminalKeepAliveService`, `TermuxLocalBridgeClient` أو الجسر Python.


## Quick Tools — تدقيق مصدر وإصلاحات أولية (2026-11-23)
- راجعت واجهة `TermuxCommandClient` الفعلية وربطت التنفيذ بالـ constructor والـ callback الموجودين؛ لا توجد حاجة إلى افتراض API بديل.
- أصلحت نص Installer لتجنب استيفاء Shell variables كأنها Kotlin identifiers.
- أصلحت runner كي يحافظ على JSON الخاص بفشل الأداة بدل إسقاطه بسبب non-zero exit code في pipeline.
- أصلحت regression test لاستخدام JSON الناتج بشكل صحيح، مع إصلاح newline fixtures وإضافة فحص إخفاء بيانات الدخول لـ Link Checker.
- أصبح Link Checker يخفي userinfo والمسار والاستعلام والـ fragment في النتائج.
- تم تحديث manifest SHA-256 بعد التعديلات.
- **المتبقي قبل أي APK:** تشغيل `python -m py_compile` واختبار `scripts/test-quicktools.py`، مراجعة syntax Kotlin/Gradle، ثم بناء debug APK. لم يثبت أي من هذه الخطوات بعد، ولم يختبر Provider على الجهاز.


## 2026-11-23 — متابعة M3U وواجهة Quick Tools
- آخر تغييرات المصدر على الفرع feature/quick-tools-20261123: دعم M3U كصيغة افتراضية، وتحسين parser/export للحفاظ على EXTINF attributes وdirectives وترتيبها واسماء القنوات العربية، وتحديث manifest إلى version 3.
- أضيفت اختبارات regression للـ round-trip وJSON/CSV إلى M3U، لكنها لم تُشغّل بعد. يلزم تشغيل python -m py_compile وscripts/test-quicktools.py ثم Gradle build على Termux.
- لا تستخدم APK الذي بُني قبل هذه التغييرات.
- طلب الواجهة التالي لم يُنفذ بعد: شبكة بطاقات مع بحث وتصنيفات، شاشة مستقلة للأداة، وإدارة إضافات تشمل الإضافة اليدوية الحالية ونسخ/استبدال الكود مع backup وفحص، والتعطيل/الحذف مع حماية الأدوات الأصلية. لا تخلط builtin مع user plugins ولا تعدّل ملفات الطرفية أو الجسر.

## 2026-11-23 — Quick Tools UI and plugin manager handoff
- واجهة المكتبة أصبحت بطاقات مع بحث وتصنيفات، وتفتح شاشة مستقلة لكل أداة.
- أضيف محرر إضافة يدوية، نسخ ومشاركة الكود، وعمليات الحفظ والاستبدال والنسخ الاحتياطي والتعطيل والتفعيل والحذف والاستعادة عبر tool_manager.py.
- إصدار الحزمة الحالي 4؛ أضيف tool_manager.py إلى ZIP provider وmanifest، مع تحديث الإصدار في Installer وQuickToolsActivity.
- مدير الإضافات لا يستبدل ملفات builtin ولا يسمح بحذفها. مجلد user منفصل، وتبقى الإضافات اليدوية خارج تحديث الحزمة.
- فحص الكود static syntax/metadata وليس sandbox؛ لا تشغّل إلا إضافات موثوقة لأنها تعمل بصلاحيات Termux.
- الاختبارات الجديدة موجودة في scripts/test-quicktools.py، ولم تُشغّل بعد. لم يُنفذ Gradle compile/build أو اختبار جهاز بعد آخر تغييرات Kotlin/Provider.
- الخطوة التالية: مزامنة الفرع على Termux، تشغيل py_compile واختبار quicktools، ثم compileDebugKotlin/assembleDebug. إذا فشل أي فحص، أصلح المصدر قبل تثبيت APK.
### Quick Tools — آخر نقطة مراجعة
- آخر التعديلات على الفرع feature/quick-tools-20261123؛ آخر commit توثيق معروف: 85a9006d4fc9620b7a88d5f857e2217738376c20.
- مكتبة الأدوات تستخدم بطاقات GridLayout بعمودين، بحثًا وتصنيفات، وصفحة تشغيل مستقلة لكل أداة.
- إدارة الإضافات اليدوية: محرر، فحص syntax/metadata، حفظ ذري، backup قبل الاستبدال والحذف، تعطيل/تفعيل، واستعادة آخر backup. الملفات الأصلية محمية ولا تتأثر بتحديث الحزمة.
- الحزمة إصدار 4، وtool_manager.py موجود في manifest وZIP provider. تمت مطابقة hashes للأصول الستة مع manifest.
- الفحص static فقط وليس sandbox؛ الإضافات تعمل بصلاحيات Termux ويجب أن تكون موثوقة.
- **لم تُشغّل الاختبارات أو Gradle بعد هذه التغييرات.** الخطوة التالية: تشغيل py_compile واختبار scripts/test-quicktools.py على Termux، ثم compileDebugKotlin وassembleDebug. لا تثبّت APK قبل نجاحها.

### Quick Tools — تصحيح فشل Kotlin
- أظهر بناء Termux خطأ `Unresolved reference: singleLine` في `QuickToolsActivity.kt` عند إعداد حقل البحث.
- الإصلاح على فرع `feature/quick-tools-20261123`: استخدام `setSingleLine(true)` بدل `singleLine = true`.
- اختبارات Python نجحت كما أبلغ المستخدم، لكن Gradle build فشل قبل إنتاج APK. بعد سحب الإصلاح أعد `:app:assembleDebug`؛ لا تنسخ أو تثبت APK ما لم ينجح البناء.


### Quick Tools — إصلاح app_process / content
- فشل تثبيت الإصدار 4 برسالة `system/bin/content[3]: app_process:/ inaccessible or not found`.
- السبب المرجح والمؤيد لطريقة الاستدعاء: بيئة RUN_COMMAND لا تضيف `/system/bin` إلى PATH، بينما سكربت Android `content` يحتاج `app_process` كأمر تابع.
- أضيف `export PATH="/system/bin:$PATH"` إلى Installer وجميع مسارات `content read` المستخدمة في إدارة الإضافات وتشغيل الأدوات.
- لا تغيير في ContentProvider أو الصلاحيات أو بروتوكول النقل.
- لم يُبنَ APK الإصلاح ولم يُختبر على الجهاز بعد.


### Quick Tools — تصحيح compileDebugKotlin بعد تعديل PATH
- سبب فشل البناء: Kotlin فسّر `$PATH` داخل string templates كمرجع Kotlin، وليس كمتغير shell.
- عُدّل Installer وموضعا النقل/التشغيل في Activity إلى `\$PATH` داخل مصدر Kotlin لإرسال `$PATH` حرفيًا إلى shell.
- يلزم إعادة بناء APK على Termux؛ لم يُتحقق من نجاح التجميع بعد.

## 2026-11-23 — إصلاح قناة نقل Quick Tools (قيد التحقق)
- آخر تعديل على `feature/quick-tools-20261123`: استبدال ContentProvider بنقل TCP أحادي الاستخدام على `127.0.0.1` مع token عشوائي، length-prefix وحدود حجم، وعدم كتابة المدخلات الحساسة إلى ملفات أو معاملات RUN_COMMAND.
- installer ينقل ZIP من APK assets عبر socket، يتحقق من manifest وSHA-256، ويستبدل مجلد builtin ذريًا مع الحفاظ على user.
- تشغيل Python وإدارة كود الإضافات يستخدمان نفس قناة socket لتمرير bytes إلى stdin واسترجاع stdout/stderr.
- حذف `QuickToolsBundleProvider.kt` وإزالة provider من Manifest. لا تغييرات على TerminalActivity أو خدمات الطرفية أو الجسر.
- اجتاز نص Python client وinstaller فحص syntax واختبارات mock محلية لبروتوكول socket وتثبيت ZIP تجريبي؛ **لم يُنفّذ Gradle بعد التعديل ولم يُختبر Android/Termux فعليًا**.
- الخطوة التالية: مزامنة الفرع، ثم على Termux تشغيل `python -m py_compile app/src/main/assets/quicktools/*.py scripts/test-quicktools.py` و`python scripts/test-quicktools.py` ثم `gradle --no-daemon :app:assembleDebug`. بعد تثبيت APK اختبر تشغيل Link Checker وIPTV Checker واستلام النتيجة. لا تعتبر النقل مثبتًا قبل نجاح هذه الخطوات.

### مراجعة أخيرة قبل البناء
- استدعاء الأدوات ومدير الإضافات يستخدم مسار مفسّر Python الكامل في Termux مع argv منفصل؛ لا توجد أوامر shell لتحميل بيانات المستخدم.
- خادم socket يقبل رمز الجلسة العشوائي فقط، مع حد لمحاولات المصادقة وtimeout، ولا يستمع خارج loopback.
- اختبارات المحاكاة المحلية لعميل النقل وInstaller التجريبي نجحت بعد فحص مسار builtin؛ **لم يُجر Gradle أو اختبار الهاتف بعد**.


## 2026-11-23 — Quick Tools v5: إضافة Python حرة + ملف + نسخ المخرجات
- Branch: `feature/quick-tools-20261123`.
- الحزمة الآن version 5 متزامنة بين `manifest.json` و`QuickToolsInstaller.kt` و`QuickToolsActivity.INSTALL_VERSION`. فُعل فحص installed_version عند فتح الشاشة لتثبيت bundle v5 تلقائيًا مع استبدال builtin فقط والحفاظ على user.
- مدير الإضافات لا يشترط قالبًا: يحفظ المصدر Python دون تعديل بعد AST syntax validation فقط، ويستنتج metadata أوليًا من constants/docstring، ويخزن الاسم والوصف والأيقونة والتصنيف في sidecar JSON. يستطيع المستخدم تعديل البيانات من الواجهة.
- Runner يختار تلقائيًا: top-level `run()` كمدخل اختياري (يدعم 0 أو 1 أو 2 positional args)، وإلا يشغل السكربت العادي بstdin/stdout/stderr capture. `input()` و`sys.stdin` يصل إليهما نص الإدخال. الإضافات القديمة ذات `TOOL_ID/run(raw, options)` تبقى مدعومة.
- ملفات Android تُختار من SAF مع دعم multi-select؛ تُقرأ خارج UI thread، وتُحوّل UTF-8/UTF-16 BOM/Windows-1256 ثم تُرسل داخل envelope مشفّر Base64 عبر socket. حد الملف/الإجمالي 22 MiB، حتى 20 ملفًا. لا يُمرر المحتوى عبر RUN_COMMAND arguments ولا يُكتب في shared storage.
- Runner يضمّن الملف النصي في input للبرامج النصية/الأدوات القديمة، وينشئ temporary files داخل Termux للسكربتات التي تستخدم `sys.argv`/argparse دون `input()`, ثم `TemporaryDirectory` ينظفها بعد انتهاء التشغيل. الملفات الأصلية لا تتغير.
- الواجهة أضافت إدارة بالضغط المطول، metadata editor، paste-and-add، replace from clipboard، copy/share/duplicate/enable/disable/restore/delete + undo prompt. النسخ الكامل والملخص، النص قابل للتحديد، والحفظ يستخدم lastOutput غير المقتطع.
- الاختبارات أضيفت إلى `scripts/test-quicktools.py` لتجربة السكربت المعياري الذي يستعمل `input()` و`print()` دون أي wrapper، و`run(text)` دون TOOL_ID، ومسار sys.argv مع اختبار cleanup، مع استمرار الاختبار القديم.
- **العمل غير متحقق على Termux بعد:** يجب تشغيل py_compile واختبار Quick Tools أولًا. عند نجاحهما يتم Gradle assembleDebug؛ ثم اختبار التثبيت والترقية v5، والإضافة الحرة القديمة والجديدة، وملف 100k سطر، والنسخ الكامل على الجهاز. لا تعلن سلامة البناء أو تجربة الجهاز قبل نتيجة فعلية.


### Missing Python dependency handling
- `quicktools.py` extracts missing module names from `ModuleNotFoundError` for standalone scripts and run adapters, exposing `missing_module` in the JSON result.
- UI prompts the user to install using pip; package field defaults to the import root but is editable to handle distribution/import-name differences. Installation is user-approved, through loopback socket and separated argv; no shell interpolation.
- Test suite includes a deliberately missing module and static UI assertion. Still pending Termux py_compile/test/build/device checks.


### Final source review notes
- Per-file removal is available in selected-input rows; the list is cleared only after a successful result. Byte buffers used for decoded source files are cleared after conversion.
- File path adapter recognizes `sys.argv`, `from sys import argv`, and `argparse`; it keeps stdin content flowing for scripts that use `input()` as well.
- Regression script now includes the exact unwrapped input()/print() acceptance script, old run(raw, options), one-argument run() without TOOL_ID, 100k-line file-envelope input, temporary path cleanup, and a missing-module test.
- Recomputed all six SHA-256 values in the v5 manifest; all match current asset file contents. No Python test, Gradle build, or device test has yet been executed after these edits.


### Legacy path-aware run adapter
- The runner statically detects path APIs in legacy `run()` tools (`os.path.exists/isfile/isdir/getsize/stat`, pathlib path methods, or `open(raw/path/text/...)`). With uploads, it supplies the temporary file path as `raw`; multiple files are processed one by one and their outputs are grouped. Text-oriented legacy tools still receive combined text.
- Added tests for single and multiple uploaded files through a legacy path-aware `run(raw, options)` and verifies all temporary file paths disappear after each execution.


## Quick Tools — Per-plugin settings v6
- Current direction: optional per-plugin schema (TOOL_SETTINGS for packaged plugins; sidecar settings JSON for user plugins), dynamic UI, independent persisted values, and settings passed through the authenticated stdin payload.
- Legacy run(raw, options) receives options["settings"]; standalone scripts can read TERMUX_TOOLBOX_SETTINGS. Existing scripts without a schema remain unchanged.
- Current bundle target version: 6. Verify manifest hashes, tests, installer version and Activity INSTALL_VERSION before building.


## 2026-11-23 — Python adaptation engine v7
- الفرع: `feature/quick-tools-20261123`.
- محرك Quick Tools يحلل كود الإضافة قبل التشغيل ويستخرج URL خارجيًا من المدخل، ويكتب نسخة تنفيذ مؤقتة داخل TemporaryDirectory للأنماط الشائعة، ثم يحذفها تلقائيًا بعد التشغيل. لا يرسل الرابط أو الكود المكيّف ضمن معاملات RUN_COMMAND (متغيرات URL المعروفة، رابط مباشر وحيد داخل استدعاء تنقل/شبكة، argparse، sys.argv[1]، وstdin/input). يبقى ملف الإضافة الأصلي دون تعديل.
- المكتبات الناقصة تُعرض للموافقة؛ التثبيت إلى `quick-tools/deps/<plugin_id>` بدل Python العام، ثم إعادة تشغيل الإضافة تلقائيًا مع بقاء النص والملفات المحددة.
- الإصدار 7 متزامن في manifest وInstaller وActivity. أضيفت حالات regression للأنماط المذكورة ولعدم استبدال base_url.
- **الحالة الحالية: تغييرات مصدرية فقط، لم تُختبر بعد على Termux.** الخطوة التالية للمستخدم: مزامنة الفرع وتشغيل py_compile واختبارات quicktools؛ بعد نجاحها Gradle assembleDebug ثم تجربة APK. اختبر أولًا إضافة صغيرة ذات رابط ثابت، ثم إضافة تستخدم argparse، ثم مكتبة ناقصة تجريبية. لا تختبر مكتبة ثقيلة/native قبل إثبات المسار الأساسي.
