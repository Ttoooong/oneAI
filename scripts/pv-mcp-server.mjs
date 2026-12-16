#!/usr/bin/env node
/**
 * 光伏工业领域 MCP 服务器（JSON-RPC 2.0 over HTTP）。
 *
 * 提供 6 个领域工具：系统效率 PR 计算、组件衰减核验、发电量估算、
 * 收益与碳减排测算、组件参数选型查询、故障处置知识检索。
 * 默认监听 127.0.0.1:8090，端点 POST /mcp。
 *
 * 启动：node scripts/pv-mcp-server.mjs
 */
import http from 'node:http';

const PORT = Number(process.env.PV_MCP_PORT || 8090);
const HOST = process.env.PV_MCP_HOST || '127.0.0.1';
const PROTOCOL_VERSION = '2024-11-05';

// 组件参数库（对应本体空间 pv_industry 中的组件与技术路线实例）
const MODULES = [
  { model: '晶科 Tiger Neo 72HL4-BDV', short: 'Tiger Neo 580W', manufacturer: '晶科能源', powerW: 580, tech: 'TOPCon', efficiencyPct: 22.65, firstYearDegradationPct: 1.0, annualDegradationPct: 0.4, tempCoeffPct: -0.30, scenario: '大型地面电站 / 主流分布式' },
  { model: '隆基 Hi-MO 9 LR8-66HGD', short: 'Hi-MO 9 660W', manufacturer: '隆基绿能', powerW: 660, tech: 'BC', efficiencyPct: 24.8, firstYearDegradationPct: 0.9, annualDegradationPct: 0.35, tempCoeffPct: -0.26, scenario: '屋顶面积有限的分布式高端市场' },
  { model: '天合 Vertex N TSM-NEG21C.20', short: 'Vertex N 620W', manufacturer: '天合光能', powerW: 620, tech: 'TOPCon', efficiencyPct: 23.0, firstYearDegradationPct: 1.0, annualDegradationPct: 0.4, tempCoeffPct: -0.30, scenario: '大型地面电站，210 大尺寸双面' },
  { model: '华晟 Sirius HS-210-B132DS', short: 'Sirius 720W', manufacturer: '华晟新能源', powerW: 720, tech: 'HJT', efficiencyPct: 23.18, firstYearDegradationPct: 0.8, annualDegradationPct: 0.25, tempCoeffPct: -0.24, scenario: '高温高辐照地区 / 高端分布式' },
  { model: '东方日升 RSM110-8-540M', short: 'RSM110-8-540M', manufacturer: '东方日升', powerW: 540, tech: 'PERC', efficiencyPct: 20.7, firstYearDegradationPct: 2.0, annualDegradationPct: 0.55, tempCoeffPct: -0.35, scenario: '对初始投资敏感的成熟项目' }
];

// 故障处置知识库（对应运维故障处置手册）
const FAULTS = [
  {
    keywords: ['逆变器', '过温', 'IGBT', '功率模块', '降额'],
    type: '逆变器功率模块过温',
    severity: '严重',
    risk: '直流侧带电，需双人作业并佩戴绝缘防护',
    rootCause: '散热风道积灰、滤网堵塞或散热风机故障导致通风量不足',
    steps: [
      '读取逆变器告警码与 IGBT 温度曲线，确认是否持续超过 85℃',
      '停机断电后清理散热风道与滤网，检查散热风机运转状态',
      '测量直流母线绝缘阻抗与各 MPPT 支路电流，定位异常组串',
      '功率模块损坏时更换备件 SP-INV-POWER（组串式逆变器功率板）',
      '恢复运行后观察 2 小时温度曲线并记录闭环报告'
    ],
    sparePart: 'SP-INV-POWER 组串式逆变器功率板',
    order: 'WO-2026-001'
  },
  {
    keywords: ['组件', '隐裂', '热斑', '接线盒', 'EL'],
    type: '组件隐裂与热斑',
    severity: '一般',
    risk: '注意高处作业与热斑烫伤风险',
    rootCause: '运输、安装机械应力损伤或接线盒虚焊进水',
    steps: [
      '使用无人机红外热成像筛查发热异常组件，定位热斑位置',
      '对疑似组串做 EL 隐裂复检，记录隐裂类型与比例',
      '检查接线盒与 MC4 连接器是否烧蚀、进水或松动',
      '更换损坏组件或接线盒（备件 SP-MOD-JB），复测 IV 曲线'
    ],
    sparePart: 'SP-MOD-JB 组件接线盒',
    order: 'WO-2026-002'
  },
  {
    keywords: ['支架', '跟踪', '失步', '电机', '角度'],
    type: '跟踪系统失步',
    severity: '一般',
    risk: '大风天气禁止登高作业，注意支架回位',
    rootCause: '驱动电机减速箱磨损或角度传感器反馈偏差',
    steps: [
      '检查跟踪控制器报警信息与角度反馈偏差',
      '检查驱动电机、减速箱是否卡滞异响，传动轴连接是否松动',
      '手动点动测试支架转动，标定零位与限位角度',
      '驱动电机损坏时更换备件 SP-TRK-MOTOR（跟踪支架驱动电机）'
    ],
    sparePart: 'SP-TRK-MOTOR 跟踪支架驱动电机',
    order: 'WO-2026-003'
  },
  {
    keywords: ['汇流箱', '绝缘', '阻抗', 'MC4', '接地'],
    type: '直流侧绝缘故障',
    severity: '严重',
    risk: '直流侧存在漏电风险，排查前须验电并穿戴绝缘防护',
    rootCause: 'MC4 连接器密封老化进水或直流线缆破损',
    steps: [
      '逐路断开组串，测量各支路绝缘阻抗定位故障组串',
      '检查 MC4 连接器密封与线缆破损点',
      '更换失效 MC4 连接器（备件 SP-MC4）并做绝缘复测',
      '检查汇流箱防雷器与接地状态'
    ],
    sparePart: 'SP-MC4 MC4 光伏连接器',
    order: 'WO-2026-004'
  }
];

const TOOLS = [
  {
    name: 'pv_pr_calc',
    description: '计算光伏电站系统效率 PR（Performance Ratio = 实际发电量 / 理论发电量 × 100%），并按行业能效评估口径给出评价与排查建议。',
    inputSchema: {
      type: 'object',
      properties: {
        actualGenerationGwh: { type: 'number', description: '统计周期实际发电量（GWh）' },
        theoreticalGenerationGwh: { type: 'number', description: '按辐照与装机容量测算的理论发电量（GWh）' },
        period: { type: 'string', description: '统计周期，例如 2026年11月（可选）' }
      },
      required: ['actualGenerationGwh', 'theoreticalGenerationGwh']
    }
  },
  {
    name: 'pv_degradation_check',
    description: '核验光伏组件衰减率是否满足行业要求：单晶首年≤3.0%、多晶首年≤2.5%、后续每年≤0.7%（光伏领跑基地标准），N 型组件常用质保首年≤1.0%、后续年≤0.4%。',
    inputSchema: {
      type: 'object',
      properties: {
        moduleType: { type: 'string', description: '组件类型：单晶 / 多晶 / N型', enum: ['单晶', '多晶', 'N型'] },
        firstYearDegradationPct: { type: 'number', description: '首年衰减率（%）' },
        annualDegradationPct: { type: 'number', description: '首年之后的年衰减率（%）' },
        years: { type: 'number', description: '已运行年限' }
      },
      required: ['moduleType', 'firstYearDegradationPct', 'annualDegradationPct', 'years']
    }
  },
  {
    name: 'pv_energy_estimate',
    description: '估算光伏电站年发电量（GWh）。支持直接给年等效利用小时数，或按年水平面辐照量与系统效率 PR 换算。公式：年发电量(GWh) = 装机容量(MW) × 年等效利用小时数 / 1000。',
    inputSchema: {
      type: 'object',
      properties: {
        capacityMw: { type: 'number', description: '装机容量（MW）' },
        annualEquivalentHours: { type: 'number', description: '年等效利用小时数（小时），优先使用' },
        annualIrradianceKwhM2: { type: 'number', description: '年水平面总辐照量（kWh/m²），未提供等效小时数时使用' },
        prPct: { type: 'number', description: '系统效率 PR（%），未提供时默认 80' }
      },
      required: ['capacityMw']
    }
  },
  {
    name: 'pv_carbon_revenue',
    description: '测算光伏电站年发电收益（万元）与二氧化碳减排量（吨 CO2）。默认电网排放因子 0.5703 kg CO2/kWh。',
    inputSchema: {
      type: 'object',
      properties: {
        generationGwh: { type: 'number', description: '年发电量（GWh）' },
        tariffYuanPerKwh: { type: 'number', description: '上网电价（元/kWh）' },
        carbonFactorKgPerKwh: { type: 'number', description: '电网排放因子（kg CO2/kWh），默认 0.5703' }
      },
      required: ['generationGwh', 'tariffYuanPerKwh']
    }
  },
  {
    name: 'pv_module_lookup',
    description: '查询光伏组件参数库：按技术路线（TOPCon/HJT/BC/PERC）或关键词（型号、厂商）返回额定功率、转换效率、衰减率、温度系数与适用场景。',
    inputSchema: {
      type: 'object',
      properties: {
        tech: { type: 'string', description: '技术路线：TOPCon / HJT / BC / PERC（可选）' },
        keyword: { type: 'string', description: '型号或厂商关键词（可选）' }
      }
    }
  },
  {
    name: 'pv_fault_guide',
    description: '根据故障现象检索光伏电站运维处置方案：返回故障类型、严重等级、风险提示、根因、处置步骤、所需备件与参考工单。',
    inputSchema: {
      type: 'object',
      properties: {
        symptom: { type: 'string', description: '故障现象描述，例如：逆变器过温告警、组件热斑隐裂、跟踪支架失步、汇流箱绝缘低' }
      },
      required: ['symptom']
    }
  }
];

function fmt(value, digits = 2) {
  return Number(value).toFixed(digits);
}

function callTool(name, args = {}) {
  switch (name) {
    case 'pv_pr_calc': {
      const actual = Number(args.actualGenerationGwh);
      const theoretical = Number(args.theoreticalGenerationGwh);
      if (!(theoretical > 0)) return { error: '理论发电量必须大于 0' };
      const pr = (actual / theoretical) * 100;
      const period = args.period ? `（${args.period}）` : '';
      let rating;
      let advice;
      if (pr >= 90) {
        rating = '优秀：达到设计预期';
        advice = '运行状态优良，保持定期清洗与巡检即可。';
      } else if (pr >= 80) {
        rating = '良好：处于行业常见区间';
        advice = '建议排查组件积灰、逆变器限功率与线缆损耗，确认是否接近设计值。';
      } else {
        rating = '偏低：低于行业常见水平';
        advice = '建议重点排查：组件清洗与遮挡、逆变器降额/故障、汇流箱与线缆损耗、辐照数据准确性、限电情况。';
      }
      return {
        text: [
          `【光伏电站系统效率（PR）测算】${period}`,
          `实际发电量：${fmt(actual)} GWh`,
          `理论发电量：${fmt(theoretical)} GWh`,
          `系统效率 PR：${fmt(pr)}%`,
          `评价：${rating}`,
          `改进建议：${advice}`,
          '参考口径：PR = 实际发电量 / 理论发电量 × 100%；T/GXDSL 046—2025 要求系统效率不低于设计值的 90%，年发电量不低于理论值的 85%。'
        ].join('\n')
      };
    }
    case 'pv_degradation_check': {
      const type = String(args.moduleType || '单晶');
      const first = Number(args.firstYearDegradationPct);
      const annual = Number(args.annualDegradationPct);
      const years = Math.max(1, Number(args.years) || 1);
      const limits = type === 'N型'
        ? { first: 1.0, annual: 0.4, label: 'N 型组件常用质保口径（首年≤1.0%，后续年≤0.4%）' }
        : type === '多晶'
          ? { first: 2.5, annual: 0.7, label: '光伏领跑基地多晶组件标准（首年≤2.5%，后续年≤0.7%）' }
          : { first: 3.0, annual: 0.7, label: '光伏领跑基地单晶组件标准（首年≤3.0%，后续年≤0.7%）' };
      const cumulative = first + annual * (years - 1);
      const firstOk = first <= limits.first;
      const annualOk = annual <= limits.annual;
      return {
        text: [
          '【光伏组件衰减率核验】',
          `组件类型：${type}，已运行 ${years} 年`,
          `首年衰减：${fmt(first)}%（限值 ≤ ${fmt(limits.first)}%）→ ${firstOk ? '合格' : '超标'}`,
          `逐年衰减：${fmt(annual)}%/年（限值 ≤ ${fmt(limits.annual)}%/年）→ ${annualOk ? '合格' : '超标'}`,
          `累计衰减估算（第 ${years} 年）：${fmt(cumulative)}%`,
          `校验结论：${firstOk && annualOk ? '满足所选标准要求' : '存在超标项，建议做 EL/IV 复检并向组件厂商发起质保索赔'}`,
          `参考口径：${limits.label}`
        ].join('\n')
      };
    }
    case 'pv_energy_estimate': {
      const capacity = Number(args.capacityMw);
      if (!(capacity > 0)) return { error: '装机容量必须大于 0' };
      let hours;
      let basis;
      if (args.annualEquivalentHours != null && Number(args.annualEquivalentHours) > 0) {
        hours = Number(args.annualEquivalentHours);
        basis = '采用输入的年等效利用小时数';
      } else if (args.annualIrradianceKwhM2 != null && Number(args.annualIrradianceKwhM2) > 0) {
        const pr = Number(args.prPct) > 0 ? Number(args.prPct) : 80;
        hours = Number(args.annualIrradianceKwhM2) * (pr / 100);
        basis = `按年辐照量 ${args.annualIrradianceKwhM2} kWh/m² × PR ${pr}% 折算（1 kWh/m² 约等于 1 峰值小时）`;
      } else {
        return { error: '请提供 annualEquivalentHours 或 annualIrradianceKwhM2' };
      }
      const gwh = capacity * hours / 1000;
      return {
        text: [
          '【光伏电站年发电量估算】',
          `装机容量：${fmt(capacity)} MW`,
          `年等效利用小时数：${fmt(hours, 0)} 小时`,
          `估算年发电量：${fmt(gwh)} GWh（约 ${fmt(gwh * 10, 0)} 万 kWh）`,
          `计算依据：${basis}`,
          '公式：年发电量(GWh) = 装机容量(MW) × 年等效利用小时数 / 1000。'
        ].join('\n')
      };
    }
    case 'pv_carbon_revenue': {
      const gen = Number(args.generationGwh);
      const tariff = Number(args.tariffYuanPerKwh);
      const factor = Number(args.carbonFactorKgPerKwh) > 0 ? Number(args.carbonFactorKgPerKwh) : 0.5703;
      if (!(gen > 0) || !(tariff > 0)) return { error: '年发电量与上网电价必须大于 0' };
      const kwh = gen * 1e6;
      const revenueWan = kwh * tariff / 1e4;
      const carbonTons = kwh * factor / 1000;
      return {
        text: [
          '【光伏电站收益与碳减排测算】',
          `年发电量：${fmt(gen)} GWh（${fmt(kwh / 1e4, 0)} 万 kWh）`,
          `上网电价：${fmt(tariff, 3)} 元/kWh`,
          `年发电收益：${fmt(revenueWan, 1)} 万元`,
          `年碳减排量：${fmt(carbonTons, 1)} 吨 CO2（排放因子 ${factor} kg CO2/kWh）`,
          '说明：收益为不含运维成本与税费的毛收入测算。'
        ].join('\n')
      };
    }
    case 'pv_module_lookup': {
      const tech = args.tech ? String(args.tech).toLowerCase() : '';
      const keyword = args.keyword ? String(args.keyword).toLowerCase() : '';
      const hits = MODULES.filter((m) => {
        const techOk = !tech || m.tech.toLowerCase() === tech;
        const kwOk = !keyword || (m.model + m.short + m.manufacturer + m.tech).toLowerCase().includes(keyword);
        return techOk && kwOk;
      });
      if (!hits.length) return { error: `没有匹配的组件，可选技术路线：TOPCon / HJT / BC / PERC` };
      const lines = ['【光伏组件参数库查询结果】'];
      hits.forEach((m, i) => {
        lines.push(`${i + 1}. ${m.model}（${m.manufacturer}）`);
        lines.push(`   技术路线：${m.tech}｜额定功率：${m.powerW}W｜效率：${m.efficiencyPct}%｜温度系数：${m.tempCoeffPct}%/℃`);
        lines.push(`   衰减：首年 ${m.firstYearDegradationPct}%，之后 ${m.annualDegradationPct}%/年｜适用场景：${m.scenario}`);
      });
      return { text: lines.join('\n') };
    }
    case 'pv_fault_guide': {
      const symptom = String(args.symptom || '').toLowerCase();
      const hit = FAULTS.find((f) => f.keywords.some((k) => symptom.includes(k.toLowerCase())));
      if (!hit) {
        return {
          text: '未匹配到已知故障类型。可尝试描述关键词：逆变器过温、组件隐裂/热斑、跟踪支架失步、汇流箱绝缘低。'
        };
      }
      const lines = [
        `【故障处置指南】${hit.type}`,
        `严重等级：${hit.severity}`,
        `风险提示：${hit.risk}`,
        `可能根因：${hit.rootCause}`,
        '处置步骤：',
        ...hit.steps.map((s, i) => `  ${i + 1}. ${s}`),
        `所需备件：${hit.sparePart}`,
        `参考工单：${hit.order}`
      ];
      return { text: lines.join('\n') };
    }
    default:
      return { error: `未知工具：${name}` };
  }
}

function handleRpc(message) {
  const { id, method, params } = message || {};
  try {
    switch (method) {
      case 'initialize':
        return {
          jsonrpc: '2.0', id,
          result: {
            protocolVersion: PROTOCOL_VERSION,
            capabilities: { tools: {} },
            serverInfo: { name: 'pv-industrial-mcp', version: '1.0.0' }
          }
        };
      case 'notifications/initialized':
        return null;
      case 'ping':
        return { jsonrpc: '2.0', id, result: { ok: true } };
      case 'tools/list':
        return { jsonrpc: '2.0', id, result: { tools: TOOLS } };
      case 'tools/call': {
        const result = callTool(params?.name, params?.arguments || {});
        if (result.error) {
          return { jsonrpc: '2.0', id, result: { content: [{ type: 'text', text: result.error }], isError: true } };
        }
        return { jsonrpc: '2.0', id, result: { content: [{ type: 'text', text: result.text }], isError: false } };
      }
      default:
        return { jsonrpc: '2.0', id, error: { code: -32601, message: `不支持的方法：${method}` } };
    }
  } catch (err) {
    return { jsonrpc: '2.0', id, error: { code: -32000, message: err?.message || '工具执行失败' } };
  }
}

const server = http.createServer((req, res) => {
  if (req.method === 'GET') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({ name: 'pv-industrial-mcp', status: 'ok', endpoint: '/mcp', tools: TOOLS.map((t) => t.name) }));
    return;
  }
  if (req.method !== 'POST') {
    res.writeHead(405, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ error: 'Method Not Allowed' }));
    return;
  }
  let body = '';
  req.setEncoding('utf8');
  req.on('data', (chunk) => { body += chunk; });
  req.on('end', () => {
    let payload;
    try {
      payload = JSON.parse(body || '{}');
    } catch {
      res.writeHead(400, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Parse error' } }));
      return;
    }
    const single = Array.isArray(payload) ? payload[0] : payload;
    const response = handleRpc(single);
    if (response === null) {
      res.writeHead(202);
      res.end();
      return;
    }
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify(response));
  });
});

server.listen(PORT, HOST, () => {
  console.log(`pv-industrial-mcp listening on http://${HOST}:${PORT}/mcp (${TOOLS.length} tools)`);
});
