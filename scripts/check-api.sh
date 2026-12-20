#!/usr/bin/env bash
# ============================================================
# 第 4 周接口冒烟脚本（核心流程：项目 → 任务 → 评论 → 状态流转 → 关联查询 → 级联删除）
#   用法：bash scripts/check-api.sh
#   前提：服务已启动（java -jar target/task-api-0.4.0.jar），空库也能跑（表由 Flyway 建）
#   可选：BASE_URL=http://127.0.0.1:8081/api bash scripts/check-api.sh
# 注意：只用 curl + python3 读 JSON，不直连数据库；跑完自动清理自己建的数据
# ============================================================
set -u
B=${BASE_URL:-http://127.0.0.1:8080/api}
PASS=0
FAIL=0
NAME="验收项目$(date +%H%M%S)"

pass() { printf "  \033[32mPASS\033[0m %s\n" "$1"; PASS=$((PASS + 1)); }
fail() { printf "  \033[31mFAIL\033[0m %s  期望=%s 实际=%s\n" "$1" "$2" "$3"; FAIL=$((FAIL + 1)); }
check() { if [ "$2" = "$3" ]; then pass "$1"; else fail "$1" "$2" "$3"; fi; }

# 从 stdin 的 JSON 里取字段：jget "d['data']['id']"
jget() { python3 -c "import sys,json;d=json.load(sys.stdin);print($1)" 2>/dev/null; }

echo "== 0. 服务是否在线 =="
CODE=$(curl -s -o /dev/null -w "%{http_code}" --max-time 3 "$B/health")
if [ "$CODE" != "200" ]; then
  echo "  服务没起来（$B/health 返回 $CODE）。先启动：java -jar target/task-api-0.4.0.jar"
  exit 1
fi
pass "健康检查 200"

echo "== 1. 项目管理 =="
R=$(curl -s -w '\n%{http_code}' -X POST "$B/projects" -H "Content-Type: application/json" \
  -d "{\"name\":\"$NAME\",\"description\":\"冒烟脚本创建\"}")
CODE=$(echo "$R" | tail -1)
PID=$(echo "$R" | head -n -1 | jget "d['data']['id']")
check "新增项目 → 201" "201" "$CODE"
[ -n "$PID" ] && pass "返回自增 id=$PID" || fail "返回自增 id" "非空" "空"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$B/projects" \
  -H "Content-Type: application/json" -d "{\"name\":\"$NAME\"}")
check "重名项目 → 409" "409" "$CODE"

echo "== 2. 任务与分页 =="
for t in 任务甲 任务乙 任务丙; do
  curl -s -o /dev/null -X POST "$B/tasks" -H "Content-Type: application/json" \
    -d "{\"projectId\":$PID,\"title\":\"$t\"}"
done
TOTAL=$(curl -s "$B/tasks?projectId=$PID&size=100" | jget "d['data']['total']")
check "该项目下 3 条任务" "3" "$TOTAL"

SIZE1=$(curl -s "$B/tasks?projectId=$PID&page=1&size=2" | jget "len(d['data']['records'])")
TOTAL1=$(curl -s "$B/tasks?projectId=$PID&page=1&size=2" | jget "d['data']['total']")
check "size=2 只返回 2 条（分页真的生效）" "2" "$SIZE1"
check "total 是总数不是本页条数" "3" "$TOTAL1"

# 列表按 id 倒序：records[0]=任务丙、[1]=任务乙、[2]=任务甲
TID=$(curl -s "$B/tasks?projectId=$PID&size=100" | jget "d['data']['records'][2]['id']")
TID2=$(curl -s "$B/tasks?projectId=$PID&size=100" | jget "d['data']['records'][1]['id']")

echo "== 3. 评论模块（新） =="
R=$(curl -s -w '\n%{http_code}' -X POST "$B/tasks/$TID/comments" -H "Content-Type: application/json" \
  -d '{"content":"联调完成，等待验收","author":"张三"}')
CODE=$(echo "$R" | tail -1)
CID=$(echo "$R" | head -n -1 | jget "d['data']['id']")
check "给任务新增评论 → 201" "201" "$CODE"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$B/tasks/999999/comments" \
  -H "Content-Type: application/json" -d '{"content":"孤儿评论","author":"张三"}')
check "评论挂到不存在的任务 → 404" "404" "$CODE"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$B/tasks/$TID/comments" \
  -H "Content-Type: application/json" -d '{"content":"   ","author":"张三"}')
check "评论内容为空白 → 400" "400" "$CODE"

CT=$(curl -s "$B/tasks/$TID/comments?size=100" | jget "d['data']['total']")
check "按任务查评论 → 1 条" "1" "$CT"

CJ=$(curl -s "$B/comments?projectId=$PID&size=100")
check "关联查询 total=1" "1" "$(echo "$CJ" | jget "d['data']['total']")"
check "JOIN 带出任务标题" "任务甲" "$(echo "$CJ" | jget "d['data']['records'][0]['taskTitle']")"
check "JOIN 带出项目名称" "$NAME" "$(echo "$CJ" | jget "d['data']['records'][0]['projectName']")"

SUM=$(curl -s "$B/projects/$PID/summary")
check "项目概览 taskCount=3" "3" "$(echo "$SUM" | jget "d['data']['taskCount']")"
check "项目概览 commentCount=1（跨表统计）" "1" "$(echo "$SUM" | jget "d['data']['commentCount']")"

# 再给任务乙挂一条评论，用于后面验证项目级联删除
curl -s -o /dev/null -X POST "$B/tasks/$TID2/comments" -H "Content-Type: application/json" \
  -d '{"content":"第二条评论","author":"李四"}'

echo "== 4. 状态机（新） =="
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X PATCH "$B/tasks/$TID/status" \
  -H "Content-Type: application/json" -d '{"status":"DOING","note":"开始开发","operator":"张三"}')
check "TODO → DOING → 200" "200" "$CODE"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X PATCH "$B/tasks/$TID/status" \
  -H "Content-Type: application/json" -d '{"status":"DONE"}')
check "DOING → DONE → 200" "200" "$CODE"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X PATCH "$B/tasks/$TID/status" \
  -H "Content-Type: application/json" -d '{"status":"TODO"}')
check "DONE → TODO（跳回）→ 409" "409" "$CODE"

LOGS=$(curl -s "$B/tasks/$TID/status-logs" | jget "len(d['data'])")
check "流转日志 2 条" "2" "$LOGS"

CODE=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$B/tasks/$TID" \
  -H "Content-Type: application/json" -d '{"status":"TODO"}')
check "PUT 里带 status 被拒 → 400（不能绕过状态机）" "400" "$CODE"

echo "== 5. 事务（状态 + 日志） =="
LONG=$(python3 -c "print('超' * 201)")
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X PATCH "$B/tasks/$TID2/status" \
  -H "Content-Type: application/json" -d "{\"status\":\"DOING\",\"note\":\"$LONG\"}")
check "备注 201 字 → 400" "400" "$CODE"
ST=$(curl -s "$B/tasks/$TID2" | jget "d['data']['status']")
check "失败后状态回滚为 TODO" "TODO" "$ST"
LG=$(curl -s "$B/tasks/$TID2/status-logs" | jget "len(d['data'])")
check "失败后没有残留日志" "0" "$LG"

echo "== 6. 级联删除 =="
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$B/projects/$PID")
check "删除项目 → 204" "204" "$CODE"
CODE=$(curl -s -o /dev/null -w "%{http_code}" "$B/tasks/$TID/comments")
check "任务的评论随项目一起删（任务已不存在 → 404）" "404" "$CODE"
CODE=$(curl -s -o /dev/null -w "%{http_code}" "$B/comments?projectId=$PID")
check "按已删项目查评论 → 404" "404" "$CODE"

echo "== 7. 文档 =="
CODE=$(curl -s -o /dev/null -w "%{http_code}" "http://127.0.0.1:8080/v3/api-docs")
check "/v3/api-docs → 200" "200" "$CODE"
CODE=$(curl -s -o /dev/null -w "%{http_code}" -L "http://127.0.0.1:8080/swagger-ui.html")
check "/swagger-ui.html → 200" "200" "$CODE"

# 清理：删掉脚本建的验收项目（若前面没删成功）
[ -n "$PID" ] && curl -s -o /dev/null -X DELETE "$B/projects/$PID"

echo "----------------------------------------"
printf "总计：\033[32m%d 通过\033[0m / \033[31m%d 失败\033[0m\n" "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ] || exit 1
