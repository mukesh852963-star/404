#!/data/data/com.termux/files/usr/bin/bash
REPO="mukesh852963-star/404"
echo "[*] GitHub Actions बिल्ड मॉनिटर शुरू हो रहा है ($REPO)..."
sleep 4

while true; do
    DATA=$(curl -s "https://api.github.com/repos/$REPO/actions/runs?per_page=1")
    STATUS=$(echo "$DATA" | python3 -c "import sys, json; r=json.load(sys.stdin)['workflow_runs'][0]; print(r['status'])" 2>/dev/null)
    CONCLUSION=$(echo "$DATA" | python3 -c "import sys, json; r=json.load(sys.stdin)['workflow_runs'][0]; print(r['conclusion'])" 2>/dev/null)
    RUN_ID=$(echo "$DATA" | python3 -c "import sys, json; r=json.load(sys.stdin)['workflow_runs'][0]; print(r['id'])" 2>/dev/null)
    SHA=$(echo "$DATA" | python3 -c "import sys, json; r=json.load(sys.stdin)['workflow_runs'][0]; print(r['head_sha'][:7])" 2>/dev/null)

    echo "[$(date +%H:%M:%S)] Commit: $SHA | Status: $STATUS | Conclusion: $CONCLUSION"

    if [ "$STATUS" = "completed" ]; then
        if [ "$CONCLUSION" = "success" ]; then
            echo "=========================================="
            echo "✅ BUILD SUCCESS! अब आप GitHub खोलकर या 'gh run download $RUN_ID' से APK डाउनलोड कर सकते हैं।"
            echo "=========================================="
            break
        else
            echo "=========================================="
            echo "❌ BUILD FAILED! एरर लॉग नीचे निकाला जा रहा है:"
            echo "=========================================="
            if command -v gh >/dev/null 2>&1; then
                gh run view "$RUN_ID" -R "$REPO" --log-failed | grep -E "e: |ERROR:|FAILURE:|Unresolved|Exception" | tail -n 25
            else
                echo "सटीक एरर देखने के लिए चलाएँ: gh auth login && gh run view $RUN_ID -R $REPO --log-failed"
            fi
            break
        fi
    fi
    sleep 6
done
