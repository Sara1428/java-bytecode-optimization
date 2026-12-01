#!/bin/bash
# CS6004 PA4: Beat the Interpreter

SOOT_JAR="soot-4.6.0-jar-with-dependencies.jar"
SRC_DIR="src"
TEST_DIR="tests"
OUT_DIR="output"

RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; NC='\033[0m'

echo -e "${YELLOW}CS6004 PA4: Beat the Interpreter${NC}"

# Delete all class files
echo -e "\n${GREEN}[1/4] Deleting all class files...${NC}"
find . -name "*.class" -delete
rm -rf "$OUT_DIR"
echo "  Done."

# Compile optimizer (Main.java)
echo -e "\n${GREEN}[2/4] Compiling optimizer...${NC}"

mkdir -p "$OUT_DIR/optimizer"

COMPILE_CMD="javac -cp $SOOT_JAR \
      -sourcepath $SRC_DIR \
      -d $OUT_DIR/optimizer \
      $SRC_DIR/Main.java"

echo "  $COMPILE_CMD"

javac -cp "$SOOT_JAR" \
      -sourcepath "$SRC_DIR" \
      -d "$OUT_DIR/optimizer" \
      "$SRC_DIR/Main.java"

if [ $? -ne 0 ]; then
    echo -e "${RED}  Compilation failed!${NC}"
    exit 1
fi
echo -e "${GREEN}  Compiled successfully -> $OUT_DIR/optimizer/${NC}"

echo -e "\n${GREEN}[3/4] Running testcases...${NC}"

TOTAL=0; PASSED=0; FAILED=0

for TEST_SRC in $(ls "$TEST_DIR"/Test*.java | sort -V); do
    BASE=$(basename "$TEST_SRC" .java)

    ORIG="$OUT_DIR/$BASE/original"
    OPT="$OUT_DIR/$BASE/optimized"
    LOG="$OUT_DIR/$BASE/optimizer.log"

    mkdir -p "$ORIG" "$OPT"

    # Compile testcase
    javac -d "$ORIG" "$TEST_SRC" 2>/dev/null
    if [ $? -ne 0 ]; then
        echo -e "  ${RED}$BASE: javac failed — skipping${NC}"
        continue
    fi

    MAIN=""
    for f in "$ORIG"/*.class; do
        name=$(basename "$f" .class)
        [[ "$name" == *'$'* ]] && continue
        if javap -cp "$ORIG" "$name" 2>/dev/null | grep -q "public static void main"; then
            MAIN="$name"; break
        fi
    done

    if [ -z "$MAIN" ]; then
        echo -e "  ${YELLOW}$BASE: no main class found — skipping${NC}"
        continue
    fi

    TOTAL=$((TOTAL + 1))
    echo -e "\n${YELLOW}=== $BASE (main: $MAIN) ===${NC}"

    BEFORE_SUM=0
    for i in {1..5}; do
        S=$(date +%s%N)
        java -Xint -cp "$ORIG" "$MAIN" > /dev/null 2>&1
        E=$(date +%s%N)
        BEFORE_SUM=$(( BEFORE_SUM + (E - S) / 1000000 ))
    done
    BEFORE=$(( BEFORE_SUM / 5 ))
    [ $BEFORE -eq 0 ] && BEFORE=1
    echo "  Before : ${BEFORE}ms (avg 5 runs, -Xint)"

    timeout 60 java \
        -cp "$OUT_DIR/optimizer:$ORIG:$SOOT_JAR" \
        Main \
        -output-dir "$OPT" \
        "$MAIN" \
        > "$LOG" 2>&1

    OPTIMIZER_EXIT=$?
    if [ $OPTIMIZER_EXIT -ne 0 ]; then
        echo -e "  ${RED}Optimizer failed (exit $OPTIMIZER_EXIT) — see $LOG${NC}"
        tail -5 "$LOG"
        FAILED=$((FAILED + 1))
        continue
    fi

    INLINED=$(grep -c "\[INLINE\].*->" "$LOG" 2>/dev/null)
    [ -z "$INLINED" ] && INLINED=0
    echo "  Inlined: $INLINED site(s)"

    AFTER_SUM=0
    for i in {1..5}; do
        S=$(date +%s%N)
        java -Xint -cp "$OPT" "$MAIN" > /dev/null 2>&1
        E=$(date +%s%N)
        AFTER_SUM=$(( AFTER_SUM + (E - S) / 1000000 ))
    done
    AFTER=$(( AFTER_SUM / 5 ))
    [ $AFTER -eq 0 ] && AFTER=1
    echo "  After  : ${AFTER}ms (avg 5 runs, -Xint)"

    IMPROVE=$(echo "scale=1; ($BEFORE - $AFTER) * 100 / $BEFORE" | bc 2>/dev/null || echo "0.0")
    echo "  Improve: ${IMPROVE}%"

    OUT_BEFORE=$(java -cp "$ORIG" "$MAIN" 2>&1)
    OUT_AFTER=$(java -cp "$OPT" "$MAIN" 2>&1)

    if [ "$OUT_BEFORE" = "$OUT_AFTER" ]; then
        PASSED=$((PASSED + 1))
        echo -e "  ${GREEN}Correctness: PASS${NC}"
    else
        FAILED=$((FAILED + 1))
        echo -e "  ${RED}Correctness: FAIL${NC}"
        echo "    Expected : $(echo "$OUT_BEFORE" | head -3)"
        echo "    Got      : $(echo "$OUT_AFTER" | head -3)"
    fi
done

# Summary
echo -e "\n${GREEN}[4/4] Summary:${NC}"
echo -e "${YELLOW}$(printf '%.0s=' {1..50})${NC}"
echo "  Total testcases : $TOTAL"
echo "  Correct (PASS)  : $PASSED"
echo "  Incorrect (FAIL): $FAILED"
echo -e "${YELLOW}$(printf '%.0s=' {1..50})${NC}"
echo ""
echo "  Output layout:"
echo "    $OUT_DIR/optimizer/           <- compiled optimizer classes"
echo "    $OUT_DIR/<Test>/original/     <- original testcase .class files"
echo "    $OUT_DIR/<Test>/optimized/    <- optimized .class files"
echo "    $OUT_DIR/<Test>/optimizer.log <- per-test optimizer log"