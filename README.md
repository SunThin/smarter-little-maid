# Smarter Little Maid（更聪明的女仆）

车万女仆（Touhou Little Maid）的附属模组：接入你自己的大语言模型（OpenAI 兼容 API），让女仆真正听懂你说话、主动找你聊天、记住你们的过往，还能执行你的命令。

> An addon for Touhou Little Maid that connects your own LLM (OpenAI-compatible API) to make maids understand you, chat proactively, remember history, and carry out your orders.

> 仓库仅供公开源码，模组下载和问题反馈请移步 CurseForge。

## 主要功能

- 主动聊天、公共聊天应答、女仆间聊天、私聊、血债血偿
- 复杂女仆 AI：找实体、找方块、攻击、移动、给物品、装备、存取物品
- 三种工作模式：更聪明的农夫、更聪明的仓管、更聪明的厨师
- 每个女仆可绑定独立配置：自定义人设、对话倾向、工作约定、记忆

## 前置依赖

- Touhou Little Maid（车万女仆）1.5.4+
- Cloth Config

## 使用方法

1. 在配置界面新建 AI 配置，填入你的 LLM 服务地址、密钥、模型名。
2. 把女仆绑定到该配置，并开启 AI 对话。

> ⚠️ 本模组不自带 AI 服务，需自行准备 OpenAI 兼容的 LLM API。多人服务器上 API 密钥会发送到服务端，请勿在不信任的服务器上使用自己的密钥。

## 构建

```bash
gradlew build
```

## 许可

[MIT](./LICENSE)，作者 SunThin。
