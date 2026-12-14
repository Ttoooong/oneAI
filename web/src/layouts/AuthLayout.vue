<template>
  <div class="auth-page">
    <section class="auth-side">
      <div class="side-brand">
        <span class="logo">oA</span>
        <span class="side-name">oneAI</span>
      </div>
      <h1>把知识、工具与模型<br />编排成可用的智能体</h1>
      <p class="side-desc">多租户知识库增强对话平台，内置工作流画布、Agent 配置、MCP 工具与技能中心。</p>
      <ul class="side-points">
        <li>知识库检索增强，引用可追溯</li>
        <li>可视化工作流，20 类节点开箱可用</li>
        <li>MCP 工具与技能沉淀，随取随用</li>
      </ul>
      <div class="side-foot">oneAI · 独立实现</div>
    </section>

    <section class="auth-form">
      <div class="auth-card card card-pad">
        <div class="form-brand">
          <span class="logo small">oA</span>
          <span>oneAI</span>
        </div>
        <RouterView />
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { RouterView } from 'vue-router'
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  background: var(--bg);
}

.auth-side {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 64px 72px;
  color: #e2e8f4;
  background: linear-gradient(155deg, #0b1220 0%, #10203a 55%, #12294a 100%);
}

.side-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 40px;
}

.logo {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #3b82f6 0%, #6366f1 100%);
  box-shadow: 0 8px 20px rgba(59, 130, 246, 0.35);
}

.logo.small {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  font-size: 12px;
}

.side-name {
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.auth-side h1 {
  margin: 0 0 18px;
  font-size: 30px;
  line-height: 1.4;
  font-weight: 650;
  letter-spacing: -0.01em;
}

.side-desc {
  margin: 0 0 26px;
  max-width: 420px;
  color: rgba(226, 232, 244, 0.62);
  font-size: 14px;
  line-height: 1.8;
}

.side-points {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.side-points li {
  position: relative;
  padding-left: 20px;
  font-size: 13.5px;
  color: rgba(226, 232, 244, 0.78);
}

.side-points li::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
}

.side-foot {
  margin-top: 48px;
  font-size: 12px;
  color: rgba(226, 232, 244, 0.36);
}

.auth-form {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
}

.auth-card {
  width: 100%;
  max-width: 404px;
  padding: 32px;
}

.form-brand {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-bottom: 22px;
  font-size: 15px;
  font-weight: 600;
}

@media (max-width: 960px) {
  .auth-page {
    grid-template-columns: minmax(0, 1fr);
  }

  .auth-side {
    display: none;
  }

  .auth-form {
    min-height: 100vh;
  }
}
</style>
