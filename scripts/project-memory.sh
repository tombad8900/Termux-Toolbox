#!/data/data/com.termux/files/usr/bin/bash
set -eu

ROOT="$(git rev-parse --show-toplevel 2>/dev/null)" || {
  echo "ERROR: ليس داخل مستودع Git"
  exit 1
}
cd "$ROOT"

case "${1:-}" in
  show)
    echo "===== SESSION HANDOFF ====="
    cat SESSION_HANDOFF.md
    echo
    echo "===== CURRENT GIT STATE ====="
    git status --short --branch
    echo
    echo "===== LAST COMMIT ====="
    git log -1 --oneline
    ;;
  checkpoint)
    if [ "$#" -lt 4 ]; then
      echo 'Usage: project-memory.sh checkpoint "المنجز" "الخطوة التالية" "التحقق والنتيجة"'
      exit 2
    fi
    DONE="$2"
    NEXT="$3"
    VALIDATION="$4"
    NOW="$(date '+%Y-%m-%d %H:%M:%S %z')"
    BRANCH="$(git branch --show-current)"
    COMMIT="$(git log -1 --format='%h %s')"
    STATUS="$(git status --short --branch)"
    DIFF="$(git diff --stat)"
    TMP="SESSION_HANDOFF.md.tmp.$$"
    trap 'rm -f "$TMP"' EXIT

    cat > "$TMP" <<EOF2
# Session Handoff

## آخر تحديث
$NOW

## ما تم
$DONE

## التحقق
$VALIDATION

## حالة Git وقت التسجيل
Branch: $BRANCH
Commit: $COMMIT

\`\`\`
$STATUS
\`\`\`

## Diff stat
\`\`\`
${DIFF:-لا توجد تغييرات tracked غير محفوظة}
\`\`\`

## الخطوة التالية
$NEXT

## تنبيه
هذه لقطة حالة وقت التسجيل؛ راجع Git والملفات قبل استكمال التنفيذ.
EOF2
    mv "$TMP" SESSION_HANDOFF.md

    {
      echo
      echo "## $NOW — Checkpoint"
      echo "- المنجز: $DONE"
      echo "- التحقق: $VALIDATION"
      echo "- الفرع: $BRANCH"
      echo "- Commit: $COMMIT"
      echo "- التالي: $NEXT"
      echo "- حالة الملفات:"
      echo '```'
      printf '%s\n' "$STATUS"
      echo '```'
    } >> WORK_LOG.md

    echo "CHECKPOINT_SAVED"
    echo "Updated: SESSION_HANDOFF.md and WORK_LOG.md"
    ;;
  *)
    echo "Commands: show | checkpoint"
    exit 2
    ;;
esac
