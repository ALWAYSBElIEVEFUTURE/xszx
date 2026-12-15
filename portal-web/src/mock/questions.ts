// 题库中心页面专属 Mock：基于 MockData.questions / subjects 组合出每个阶段可翻页的题目列表
import { MockData, findCatalogById } from '@/mock/data'

export type QuestionType = 'single' | 'multiple' | 'judge' | 'short'
export type QuestionDifficulty = 'easy' | 'medium' | 'hard'

export interface QuestionOption {
  id: string
  content: string
  correct: boolean
}

export interface QuestionItem {
  id: number
  /** 题干（字段名沿用原型 MockData 的 subject 字段语义） */
  subject: string
  type: QuestionType
  difficulty: QuestionDifficulty
  catalogId: string
  catalogName: string
  tags: string[]
  options: QuestionOption[]
  analysis: string
  status: string
  /** 原型中随机展示的「X 人做过 / 正确率 Y%」，此处改为按题号确定性生成 */
  doneCount: number
  accuracy: number
}

interface RawQuestion {
  id: number
  subject: string
  type: QuestionType
  difficulty: QuestionDifficulty
  catalogId: string
  catalogName: string
  tags: string[]
  options: QuestionOption[]
  analysis: string
  status: string
}

interface QuestionSeed {
  type: QuestionType
  difficulty: QuestionDifficulty
  tags: string[]
  stem: string
  options?: Array<[string, boolean]>
  analysis: string
}

interface GenericTemplate {
  type: QuestionType
  difficulty: QuestionDifficulty
  stem: (topic: string) => string
  options?: Array<[string, boolean]>
  analysis: (topic: string) => string
}

function buildStats(id: number): { doneCount: number; accuracy: number } {
  return {
    doneCount: 100 + ((id * 137 + 23) % 401),
    accuracy: 60 + ((id * 53 + 7) % 31)
  }
}

function makeOptions(list: Array<[string, boolean]>): QuestionOption[] {
  return list.map(([content, correct], index) => ({
    id: String.fromCharCode(97 + index),
    content,
    correct
  }))
}

// ============================
// 各阶段主题题库（优先展示与学科相关的题目）
// ============================
const CATALOG_SEEDS: Record<string, QuestionSeed[]> = {
  c001: [
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['RAG', '检索增强'],
      stem: '在RAG检索增强链路中，文档切分（Chunking）的主要目的是什么？',
      options: [
        ['控制上下文长度并提升检索相关性', true],
        ['加密原始文档内容', false],
        ['加快模型预训练速度', false],
        ['替代向量数据库存储', false]
      ],
      analysis: '合理切分可以在控制上下文长度的同时保证语义完整，提升召回与生成质量。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['Agent', '工具调用'],
      stem: '构建Agent智能体应用时，以下哪些做法有助于提升稳定性？',
      options: [
        ['限制最大迭代轮次', true],
        ['为工具调用增加超时与重试', true],
        ['记录关键步骤日志便于排查', true],
        ['完全忽略工具返回的错误', false]
      ],
      analysis: '限制轮次、超时重试、可观测日志都能避免死循环与故障扩散；忽略错误会导致模型反复试错。'
    },
    {
      type: 'judge',
      difficulty: 'easy',
      tags: ['Prompt', '提示词'],
      stem: '编写Prompt时，提供清晰的输出格式要求和示例通常有助于提升模型输出稳定性。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: '明确的格式约束与少样本示例可以显著降低输出漂移，提升结构化解析成功率。'
    },
    {
      type: 'short',
      difficulty: 'hard',
      tags: ['MCP', '协议'],
      stem: '请简述MCP协议在AI应用中的作用，以及它解决了什么问题。',
      analysis:
        'MCP用于以统一协议向大模型提供工具与上下文能力，降低不同模型、不同工具之间的集成复杂度，减少重复适配开发。'
    },
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['向量检索', 'Embedding'],
      stem: '在语义检索场景中，Embedding向量的主要作用是？',
      options: [
        ['将文本映射为可计算相似度的稠密向量', true],
        ['直接生成最终答案', false],
        ['压缩图片体积', false],
        ['替代数据库事务', false]
      ],
      analysis: 'Embedding把文本转换为稠密向量，通过向量相似度实现语义层面的召回。'
    }
  ],
  c006: [
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['IoC', 'DI'],
      stem: '关于Spring中的IoC与DI，下列说法正确的是？',
      options: [
        ['IoC是控制反转思想，DI是其具体实现方式', true],
        ['IoC与DI是完全无关的两个概念', false],
        ['DI会替代Spring容器', false],
        ['IoC只能用于Web项目', false]
      ],
      analysis: 'IoC（控制反转）是一种设计思想，DI（依赖注入）是实现IoC的具体方式。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['AOP', '事务'],
      stem: '以下哪些场景适合使用Spring AOP？',
      options: [
        ['统一记录接口日志', true],
        ['统一处理方法鉴权', true],
        ['统一异常包装与处理', true],
        ['替代所有业务逻辑判断', false]
      ],
      analysis: 'AOP适合处理横切关注点，如日志、鉴权、事务、异常；核心业务逻辑仍应写在业务层。'
    },
    {
      type: 'judge',
      difficulty: 'easy',
      tags: ['Bean', '生命周期'],
      stem: 'Spring中单例Bean在非懒加载情况下默认会在容器启动时完成实例化。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: 'Spring单例Bean默认预实例化（eager），配置lazy-init后才延迟创建。'
    },
    {
      type: 'short',
      difficulty: 'hard',
      tags: ['事务', '传播行为'],
      stem: '请说明Spring事务传播行为REQUIRED与REQUIRES_NEW的区别。',
      analysis:
        'REQUIRED：当前存在事务则加入，否则新建事务；REQUIRES_NEW：总是新建事务，若当前已存在事务则将其挂起。'
    },
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['SpringBoot', '自动配置'],
      stem: 'Spring Boot自动配置的核心注解是？',
      options: [
        ['@SpringBootApplication', true],
        ['@EnableWebMvc', false],
        ['@Repository', false],
        ['@MapperScan', false]
      ],
      analysis: '@SpringBootApplication是组合注解，包含@SpringBootConfiguration、@EnableAutoConfiguration和@ComponentScan。'
    }
  ],
  c004: [
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['MySQL', '索引'],
      stem: '在MySQL的InnoDB存储引擎中，聚簇索引叶子节点存储的是什么？',
      options: [
        ['完整的数据行', true],
        ['仅主键值', false],
        ['仅索引列', false],
        ['指向磁盘页的指针', false]
      ],
      analysis: 'InnoDB聚簇索引叶子节点存放整行数据，二级索引叶子节点存放主键值。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['事务', '隔离级别'],
      stem: '以下哪些属于MySQL事务的ACID特性？',
      options: [
        ['原子性（Atomicity）', true],
        ['一致性（Consistency）', true],
        ['隔离性（Isolation）', true],
        ['持久性（Durability）', true]
      ],
      analysis: 'ACID即原子性、一致性、隔离性、持久性，是事务的四大基本特性。'
    },
    {
      type: 'judge',
      difficulty: 'easy',
      tags: ['SQL', '索引'],
      stem: '在索引列上使用函数或对字段做隐式类型转换，可能导致索引失效。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: '对索引列做函数运算、隐式类型转换或左模糊匹配都可能破坏索引有序性，导致无法命中索引。'
    },
    {
      type: 'short',
      difficulty: 'hard',
      tags: ['SQL优化', '执行计划'],
      stem: '请简述使用EXPLAIN分析慢SQL时，通常重点关注哪些字段。',
      analysis:
        '重点关注type（访问类型）、key（实际使用的索引）、rows（预估扫描行数）、Extra（如Using index、Using filesort、Using temporary）等字段。'
    },
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['SQL', '基础'],
      stem: '以下哪个SQL语句用于查询students表中年龄大于18的记录？',
      options: [
        ['SELECT * FROM students WHERE age > 18', true],
        ['SELECT * FROM students ORDER BY age', false],
        ['UPDATE students SET age = 18', false],
        ['DELETE FROM students WHERE age > 18', false]
      ],
      analysis: '查询使用SELECT，条件过滤使用WHERE子句。'
    }
  ],
  c007: [
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['Redis', '数据结构'],
      stem: 'Redis中用于实现排行榜功能最常用的数据结构是？',
      options: [
        ['有序集合ZSet', true],
        ['字符串String', false],
        ['列表List', false],
        ['集合Set', false]
      ],
      analysis: 'ZSet通过分值自动排序，非常适合排行榜、延时队列等按分数排序的场景。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['缓存', '缓存穿透'],
      stem: '以下哪些属于常见的缓存问题及应对思路？',
      options: [
        ['缓存穿透：使用布隆过滤器或缓存空值', true],
        ['缓存击穿：使用互斥锁或逻辑过期', true],
        ['缓存雪崩：过期时间加随机值或多级缓存', true],
        ['缓存命中率低：直接关闭缓存', false]
      ],
      analysis: '穿透、击穿、雪崩是三类典型缓存问题，分别对应不同的防护策略；直接关闭缓存会放大数据库压力。'
    },
    {
      type: 'judge',
      difficulty: 'medium',
      tags: ['Redis', '持久化'],
      stem: 'Redis的RDB持久化方式会在内存中生成数据快照并写入磁盘。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: 'RDB通过生成某一时刻的数据快照落盘；AOF则记录写命令日志。'
    },
    {
      type: 'short',
      difficulty: 'medium',
      tags: ['Redis', '过期策略'],
      stem: '请简述Redis的过期键删除策略。',
      analysis: 'Redis采用惰性删除与定期删除相结合的策略：访问时检查过期则删除，同时周期性抽样删除过期键。'
    },
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['Redis', '分布式锁'],
      stem: '使用Redis的SET命令实现分布式锁时，通常需要搭配哪些参数？',
      options: [
        ['NX与过期时间（EX/PX）', true],
        ['仅使用INCR', false],
        ['仅使用LPUSH', false],
        ['仅使用HGETALL', false]
      ],
      analysis: 'SET key value NX EX seconds可以原子地完成“不存在才设置”并附加过期时间，避免死锁。'
    }
  ],
  c008: [
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['注册中心', '服务发现'],
      stem: '在微服务架构中，服务注册与发现中心的主要作用是？',
      options: [
        ['维护服务实例列表并支持动态发现', true],
        ['存储所有业务数据', false],
        ['替代消息队列', false],
        ['直接生成前端页面', false]
      ],
      analysis: '服务注册与发现中心记录服务实例地址，支持实例上下线与客户端动态发现。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['网关', '限流'],
      stem: '以下哪些属于微服务API网关的常见能力？',
      options: [
        ['统一路由转发', true],
        ['鉴权与限流', true],
        ['访问日志与监控', true],
        ['替代所有服务间RPC', false]
      ],
      analysis: 'API网关承担南北向流量的路由、鉴权、限流、日志等职责，不替代服务之间的内部调用。'
    },
    {
      type: 'judge',
      difficulty: 'easy',
      tags: ['熔断', '降级'],
      stem: '服务熔断后，在满足恢复条件前，请求会被快速失败，避免故障扩散。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: '熔断器打开期间快速失败并走降级逻辑，经过冷却后进入半开状态试探恢复。'
    },
    {
      type: 'short',
      difficulty: 'hard',
      tags: ['分布式事务', '一致性'],
      stem: '请简述最终一致性方案相比强一致事务在微服务中的优势与代价。',
      analysis:
        '优势是降低服务间耦合与锁竞争、提升可用性和吞吐；代价是短时间内数据可能不一致，需要补偿、重试与幂等设计。'
    },
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['配置中心'],
      stem: '以下哪项最适合作为微服务配置中心的职责？',
      options: [
        ['集中管理配置并支持动态刷新', true],
        ['执行业务订单支付', false],
        ['负责前端路由渲染', false],
        ['存储用户头像文件', false]
      ],
      analysis: '配置中心用于集中管理各环境配置、权限与版本，并支持客户端动态刷新。'
    }
  ],
  c009: [
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['Python', '数据类型'],
      stem: '以下哪个Python内置类型是不可变类型？',
      options: [
        ['tuple', true],
        ['list', false],
        ['dict', false],
        ['set', false]
      ],
      analysis: 'tuple（元组）不可变；list、dict、set都是可变容器类型。'
    },
    {
      type: 'multiple',
      difficulty: 'easy',
      tags: ['Python', '数据结构'],
      stem: '以下哪些是Python中的内置容器类型？',
      options: [
        ['list', true],
        ['tuple', true],
        ['dict', true],
        ['interface', false]
      ],
      analysis: 'list、tuple、dict、set是Python常用内置容器类型，interface不是Python关键字或内置类型。'
    },
    {
      type: 'judge',
      difficulty: 'medium',
      tags: ['Python', 'GIL'],
      stem: 'CPython中GIL意味着同一进程内多线程在多核CPU上无法并行执行Python字节码。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: 'GIL保证同一时刻只有一个线程执行Python字节码，CPU密集型任务需借助多进程或C扩展释放GIL。'
    },
    {
      type: 'short',
      difficulty: 'medium',
      tags: ['Python', '装饰器'],
      stem: '请简述Python装饰器的作用，并说明它通常基于什么语言特性实现。',
      analysis: '装饰器可在不修改原函数代码的前提下增强函数行为，通常基于闭包和“函数是一等公民”的特性实现。'
    },
    {
      type: 'single',
      difficulty: 'medium',
      tags: ['Python', '生成器'],
      stem: 'Python中使用yield关键字的函数会返回什么？',
      options: [
        ['生成器对象', true],
        ['列表', false],
        ['字符串', false],
        ['None', false]
      ],
      analysis: '包含yield的函数是生成器函数，调用后返回生成器对象，通过迭代按需产出值。'
    }
  ],
  c010: [
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['设计基础', '色彩'],
      stem: '在UI设计中，互补色通常指的是色轮上什么关系的颜色？',
      options: [
        ['相对位置（相差约180°）', true],
        ['紧邻的颜色', false],
        ['明度完全相同的颜色', false],
        ['黑、白、灰组成的颜色', false]
      ],
      analysis: '互补色位于色轮相对位置（相差约180°），对比强烈，常用于强调与视觉焦点。'
    },
    {
      type: 'multiple',
      difficulty: 'medium',
      tags: ['UI设计', '排版'],
      stem: '以下哪些是优秀界面排版常用的原则？',
      options: [
        ['对齐与秩序', true],
        ['对比与层级', true],
        ['留白与呼吸感', true],
        ['尽量堆叠更多字体和颜色', false]
      ],
      analysis: '对齐、对比、留白与一致性共同建立清晰的视觉层级；过多字体和颜色会破坏整体感。'
    },
    {
      type: 'judge',
      difficulty: 'easy',
      tags: ['AIGC', '视觉创作'],
      stem: '使用AIGC工具生成视觉素材时，仍需要人工审核版权与内容合规性。',
      options: [
        ['正确', true],
        ['错误', false]
      ],
      analysis: 'AIGC产出可能存在版权、事实性与合规风险，发布前必须经过人工审核。'
    },
    {
      type: 'short',
      difficulty: 'medium',
      tags: ['设计规范', '组件'],
      stem: '请简述一个设计系统中「设计规范」与「可复用组件」之间的关系。',
      analysis:
        '设计规范定义色彩、字体、间距、圆角等基础规则；可复用组件将规范固化为统一实现，保证多页面视觉与交互一致并提升协作效率。'
    },
    {
      type: 'single',
      difficulty: 'easy',
      tags: ['色彩', '对比度'],
      stem: '为保证正文在界面上的可读性，文字与背景通常需要满足什么要求？',
      options: [
        ['具备足够的对比度', true],
        ['保持完全相同的明度', false],
        ['颜色数量越多越好', false],
        ['字号越小越好', false]
      ],
      analysis: '文字与背景需要有足够的明度/色彩对比度，才能保证不同设备与光线下的可读性。'
    }
  ]
}

// ============================
// 通用填充题目模板（阶段题目数量较多时轮换使用）
// ============================
const GENERIC_TEMPLATES: GenericTemplate[] = [
  {
    type: 'single',
    difficulty: 'easy',
    stem: topic => `在「${topic}」相关实践中，以下哪项做法最符合最佳实践？`,
    options: [
      ['先理解业务目标与约束，再选择合适的技术方案', true],
      ['忽略业务场景，直接套用默认配置', false],
      ['只关注实现速度，不考虑可维护性', false],
      ['出现问题时不定位根因，直接忽略', false]
    ],
    analysis: topic => `学习与实践「${topic}」时应先明确目标与边界，再结合场景做技术选型，兼顾可维护性与可观测性。`
  },
  {
    type: 'multiple',
    difficulty: 'medium',
    stem: topic => `以下哪些属于「${topic}」实践中需要重点保障的质量维度？`,
    options: [
      ['功能正确性', true],
      ['可维护性', true],
      ['可观测性', true],
      ['完全忽略边界条件', false]
    ],
    analysis: topic => `「${topic}」的工程实践不仅要保证功能正确，还需要兼顾可维护、可观测以及边界与异常场景处理。`
  },
  {
    type: 'judge',
    difficulty: 'medium',
    stem: topic => `在「${topic}」中，只要功能能够运行，就不需要考虑异常处理和边界情况。`,
    options: [
      ['正确', false],
      ['错误', true]
    ],
    analysis: topic => '异常处理与边界情况是保障系统稳定性的重要环节，功能可运行并不代表实现是健壮的。'
  },
  {
    type: 'short',
    difficulty: 'medium',
    stem: topic => `请简述「${topic}」的核心目标，以及在实际项目中落地时需要注意的要点。`,
    analysis: topic =>
      `「${topic}」的核心目标是结合具体业务场景解决实际问题。落地时需要注意明确需求边界、选择合适方案、做好异常处理与测试验证，并保持代码规范与可维护性。`
  },
  {
    type: 'single',
    difficulty: 'medium',
    stem: topic => `学习「${topic}」时，遇到报错信息首先应该怎么做？`,
    options: [
      ['仔细阅读错误信息并定位根本原因', true],
      ['直接删除所有相关代码', false],
      ['忽略错误继续运行', false],
      ['随意修改配置直到报错消失', false]
    ],
    analysis: topic => '排查问题的第一步是阅读错误堆栈与日志，结合上下文定位根因，再针对性地修复。'
  },
  {
    type: 'multiple',
    difficulty: 'hard',
    stem: topic => `在「${topic}」项目中，以下哪些做法有助于降低线上风险？`,
    options: [
      ['补充关键路径的自动化测试', true],
      ['采用灰度发布并观察指标', true],
      ['配置完善的监控与告警', true],
      ['跳过代码评审直接上线', false]
    ],
    analysis: topic => '测试、灰度发布、监控告警和代码评审都是降低「' + topic + '」线上风险的有效手段。'
  },
  {
    type: 'judge',
    difficulty: 'easy',
    stem: topic => '学习「' + topic + '」时，结合原理理解与动手实践通常比只背结论更有效。',
    options: [
      ['正确', true],
      ['错误', false]
    ],
    analysis: () => '原理理解有助于迁移和排查问题，动手实践能够加深记忆并暴露认知盲区。'
  },
  {
    type: 'short',
    difficulty: 'hard',
    stem: topic => `在「${topic}」实践中，如何定位并解决一个典型性能问题？请写出你的思路。`,
    analysis: topic =>
      `首先明确性能指标与复现路径，其次通过监控、日志和性能分析工具定位瓶颈，提出假设并做对比实验验证，最后实施优化并持续观测效果，避免凭经验盲目修改。`
  },
  {
    type: 'single',
    difficulty: 'hard',
    stem: topic => `关于「${topic}」的性能优化，以下说法正确的是？`,
    options: [
      ['应先通过指标与性能分析找到瓶颈，再针对性优化', true],
      ['优化时不需要量化指标，凭感觉即可', false],
      ['只要增加机器数量就能解决所有性能问题', false],
      ['优化完成后不需要回归验证', false]
    ],
    analysis: topic => '性能优化应遵循“度量—定位—优化—验证”的闭环，避免过早优化和无效改动。'
  },
  {
    type: 'multiple',
    difficulty: 'easy',
    stem: topic => `评估「${topic}」技术方案时，通常需要综合考虑哪些因素？`,
    options: [
      ['性能与稳定性', true],
      ['实现与维护成本', true],
      ['团队技术栈匹配度', true],
      ['仅凭个人偏好决定', false]
    ],
    analysis: topic => '技术选型应综合性能、成本、团队能力与业务演进预期等因素，而非仅凭个人偏好。'
  },
  {
    type: 'judge',
    difficulty: 'hard',
    stem: topic => `在「${topic}」项目中，为了赶进度可以长期跳过代码评审与测试，这不会带来质量风险。`,
    options: [
      ['正确', false],
      ['错误', true]
    ],
    analysis: () => '跳过评审与测试会显著增加缺陷与回归风险，短期看似提速，长期会付出更高维护成本。'
  },
  {
    type: 'short',
    difficulty: 'easy',
    stem: topic => `请结合「${topic}」，谈谈你对“先理解原理，再选择工具”的看法。`,
    analysis: topic =>
      `理解「${topic}」的底层原理有助于判断工具适用边界与问题根因；工具会更新换代，但原理能帮助我们在不同场景下做出更合理的选择。`
  }
]

const CATALOG_TAG_POOLS: Record<string, string[]> = {
  c001: ['大模型', 'Agent', 'Prompt', 'RAG', '向量检索'],
  c006: ['Spring', 'IoC', 'AOP', '事务', 'SpringBoot'],
  c004: ['MySQL', '索引', '事务', 'SQL优化', '锁'],
  c007: ['Redis', '缓存', '持久化', '分布式锁', '数据结构'],
  c008: ['微服务', '网关', '熔断', '限流', '注册中心'],
  c009: ['Python', '基础', '装饰器', '生成器', '数据结构'],
  c010: ['UI设计', '色彩', '排版', 'AIGC', '设计规范']
}

const catalogCache = new Map<string, QuestionItem[]>()
let nextGeneratedIdBase = 10000

function buildQuestion(
  id: number,
  catalogId: string,
  catalogName: string,
  seed: QuestionSeed
): QuestionItem {
  const stats = buildStats(id)
  return {
    id,
    subject: seed.stem,
    type: seed.type,
    difficulty: seed.difficulty,
    catalogId,
    catalogName,
    tags: seed.tags.slice(),
    options: seed.options ? makeOptions(seed.options) : [],
    analysis: seed.analysis,
    status: 'published',
    ...stats
  }
}

function getBaseQuestionsForCatalog(catalogId: string, catalogName: string): RawQuestion[] {
  const allQuestions = MockData.questions as unknown as RawQuestion[]
  // 优先按 catalogId 匹配；无匹配时兜底按阶段名匹配（与原型脚本逻辑保持一致）
  const byId = allQuestions.filter(item => item.catalogId === catalogId)
  if (byId.length > 0) return byId
  return allQuestions.filter(item => item.catalogName === catalogName)
}

/**
 * 获取某阶段下的题目列表：
 * 1. MockData.questions 中已有的真实 mock 题目优先保留；
 * 2. 追加该阶段的主题题目；
 * 3. 不足阶段题目数量时用通用模板补齐，保证分页与筛选有足够数据。
 */
export function getQuestionsByCatalogId(catalogId: string): QuestionItem[] {
  if (!catalogId) return []
  const cached = catalogCache.get(catalogId)
  if (cached) return cached

  const found = findCatalogById(catalogId) as unknown as {
    catalog: { id: string; name: string; count: number }
    subject: { id: string; name: string }
  } | null
  if (!found) return []

  const catalog = found.catalog
  const catalogName = catalog.name
  const targetCount = Math.max(Number(catalog.count) || 0, 0)
  const items: QuestionItem[] = []

  // 1. 已有 mock 题目
  getBaseQuestionsForCatalog(catalogId, catalogName).forEach(raw => {
    items.push({
      ...raw,
      tags: Array.isArray(raw.tags) ? raw.tags.slice() : [],
      options: Array.isArray(raw.options) ? raw.options.map(option => ({ ...option })) : [],
      ...buildStats(raw.id)
    })
  })

  const idBase = nextGeneratedIdBase
  nextGeneratedIdBase += 1000
  let generatedSeq = 0
  const nextId = () => idBase + generatedSeq++

  // 2. 阶段主题题目
  const seeds = CATALOG_SEEDS[catalogId] || []
  for (const seed of seeds) {
    if (items.length >= targetCount) break
    items.push(buildQuestion(nextId(), catalogId, catalogName, seed))
  }

  // 3. 通用模板补齐
  const tagPool = CATALOG_TAG_POOLS[catalogId] || [catalogName, '综合练习', '知识点']
  let fillerIndex = 0
  while (items.length < targetCount) {
    const template = GENERIC_TEMPLATES[fillerIndex % GENERIC_TEMPLATES.length]
    const firstTag = tagPool[fillerIndex % tagPool.length]
    const secondTag = tagPool[(fillerIndex + 1) % tagPool.length]
    const tags = firstTag === secondTag ? [firstTag] : [firstTag, secondTag]
    items.push(
      buildQuestion(nextId(), catalogId, catalogName, {
        type: template.type,
        difficulty: template.difficulty,
        tags,
        stem: template.stem(catalogName),
        options: template.options,
        analysis: template.analysis(catalogName)
      })
    )
    fillerIndex++
  }

  catalogCache.set(catalogId, items)
  return items
}
