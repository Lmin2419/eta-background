// DesktopScreensRenderTest.kt chatState @ bc970716. Preview fixture only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskFrame } from './desktopControls';
export const chatExample:DeskFrame={
  "t": "snapshot",
  "sessionId": "s1",
  "cursor": 9,
  "hasMore": false,
  "title": "修复登录页的空指针",
  "queue": [
    {
      "id": "q1",
      "text": "顺便看看注册页有没有同样的问题",
      "placement": "steering"
    }
  ],
  "stats": {
    "turns": 1,
    "steps": 2,
    "llmMs": 6200,
    "toolMs": 800,
    "ttftMs": 1400,
    "ttftSteps": 2,
    "decodeMs": 3000,
    "decodeTokens": 180
  },
  "usage": {
    "uncachedInputTokens": 3200,
    "outputTokens": 180,
    "cacheReadTokens": 18000,
    "cacheWriteTokens": 0
  },
  "pressure": {
    "pressureTokens": 21200,
    "contextWindow": 1000000
  },
  "subagents": [
    {
      "id": "c9",
      "mode": "continuable",
      "label": "检查注册页",
      "createdAt": 1
    }
  ],
  "items": [
    {
      "k": "turn_start",
      "seq": 1,
      "time": 1794200000000,
      "turn": 1
    },
    {
      "k": "user",
      "seq": 2,
      "time": 1794200000000,
      "id": "u",
      "text": "登录页点提交会崩，帮我查一下",
      "source": "user"
    },
    {
      "k": "step_start",
      "seq": 3,
      "time": 1794200000100,
      "turn": 1,
      "step": 1
    },
    {
      "k": "assistant",
      "seq": 4,
      "time": 1794200002000,
      "id": "a",
      "turn": 1,
      "step": 1,
      "firstTokenAt": 1794200000800,
      "model": {
        "provider": "deepseek",
        "model": "deepseek-v4-pro"
      },
      "blocks": [
        {
          "type": "reasoning",
          "text": "先看看提交按钮的处理函数和最近的修改。"
        },
        {
          "type": "tool",
          "id": "c1",
          "name": "bash",
          "args": "{\"command\":\"git log -3 --oneline -- src/login\",\"description\":\"查看登录模块最近的提交\"}"
        }
      ],
      "usage": {
        "input": 1200,
        "output": 60,
        "cacheRead": 9000
      }
    },
    {
      "k": "tool_call",
      "seq": 5,
      "time": 1794200002100,
      "callId": "c1",
      "name": "bash"
    },
    {
      "k": "tool_result",
      "seq": 6,
      "time": 1794200002900,
      "callId": "c1",
      "isError": false,
      "text": "a1b2c3 refactor(login): 提取表单校验\n9f8e7d fix: 记住账号"
    },
    {
      "k": "step_start",
      "seq": 7,
      "time": 1794200003000,
      "turn": 1,
      "step": 2
    },
    {
      "k": "assistant",
      "seq": 8,
      "time": 1794200006000,
      "id": "b",
      "turn": 1,
      "step": 2,
      "firstTokenAt": 1794200003700,
      "model": {
        "provider": "deepseek",
        "model": "deepseek-v4-pro"
      },
      "blocks": [
        {
          "type": "text",
          "text": "问题出在 `validate()` 返回 `null` 时没有判空，最近一次重构引入的。"
        }
      ],
      "usage": {
        "input": 2000,
        "output": 120,
        "cacheRead": 9000
      }
    },
    {
      "k": "turn_end",
      "seq": 9,
      "time": 1794200006200,
      "turn": 1,
      "reason": "completed"
    },
    {
      "k": "trigger",
      "seq": 10,
      "time": 1794200007000,
      "id": "t1",
      "kind": "subagent-settled",
      "text": "Background subagent c9 finished.",
      "summary": "检查注册页 已完成"
    }
  ]
};
