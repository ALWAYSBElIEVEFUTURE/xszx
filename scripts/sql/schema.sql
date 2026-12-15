-- ============================================================
-- 云枢智学 · 数据库初始化脚本（schema.sql）
-- 对应设计文档：docs/design/03.数据库设计.md
-- 规范依据：docs/rules/database-rules.md（本脚本严格遵守）
--
-- 全局约定：
--   1. 主键统一自增，命名 id；字段一律 snake_case
--   2. 禁止物理外键（FOREIGN KEY），表间用 <实体>_id 逻辑关联，应用层负责关联校验
--   3. 时间字段 DATETIME，统一 UTC 存储；展示层转 Asia/Shanghai
--   4. 状态字段取值有限且注释文档化；必填字段 NOT NULL，默认值有业务含义
--   5. 业务唯一值使用唯一约束（uk_ 前缀）
--   6. 全站业务表逻辑删除（delete_flag，MyBatis-Plus 逻辑删除插件）；
--      例外：operation_log（审计日志，清空=硬删除）、role_permission（全量覆盖=物理替换）
-- 建库：
--   CREATE DATABASE IF NOT EXISTS yszx DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
--
-- 字符集（必须保留）：本脚本含中文与 emoji 种子数据，若客户端连接字符集不是 utf8mb4
-- （如 mysql CLI 在非 UTF-8 locale 下回退到 latin1/cp1252），文件字节会被按 cp1252 解释
-- 后重新以 utf8mb4 落库，种子数据会变成「Ã¨Â¶â€¦」形式的乱码。
-- SET NAMES 显式声明客户端字符集，使脚本不依赖执行环境的 locale 与客户端默认值。
-- ============================================================

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `yszx` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `yszx`;

-- ============================================================
-- 一、学员端账号（auth / student）
-- ============================================================

-- 学员表（前台注册产生，后台学员管理只读维护状态，不新增不编辑资料）
DROP TABLE IF EXISTS `student`;
CREATE TABLE `student` (
  `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `mobile`              VARCHAR(11)     NOT NULL                COMMENT '手机号（11 位，登录账号，唯一）',
  `password_hash`       VARCHAR(100)    NOT NULL                COMMENT '密码哈希（BCrypt）',
  `nickname`            VARCHAR(50)     NOT NULL                COMMENT '用户名（个人中心可编辑，必填）',
  `avatar`              VARCHAR(500)    NULL                    COMMENT '头像 URL（MinIO，未设置显示默认头像）',
  `email`               VARCHAR(100)    NULL                    COMMENT '邮箱（可编辑；全局唯一，允许多行 NULL）',
  `gender`              TINYINT         NOT NULL DEFAULT 0      COMMENT '性别：0 保密 / 1 男 / 2 女',
  `preferred_subject_id` BIGINT UNSIGNED NULL                   COMMENT '技术方向（逻辑关联 subject.id，可空；新手引导/注册后所选）',
  `guide_finished`      TINYINT         NOT NULL DEFAULT 0      COMMENT '新手引导是否已看过：0 未看过 / 1 已看过（开始学习或跳过均置 1）',
  `status`              TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 已启用 / 0 已禁用',
  `last_login_at`       DATETIME        NULL                    COMMENT '最后登录时间（UTC）',
  `created_at`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间（UTC）',
  `updated_at`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`         TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_student_mobile` (`mobile`),
  UNIQUE KEY `uk_student_email` (`email`),
  KEY `idx_student_created_at` (`created_at`),
  KEY `idx_student_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学员表';

-- ============================================================
-- 二、内容管理（subject / course / question / interviewbank / route）
-- ============================================================

-- 学科表（8 个 AI 学科 + 可新增；既是题库/路线的挂载维度，也是 AI 面试的「方向」）
DROP TABLE IF EXISTS `subject`;
CREATE TABLE `subject` (
  `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`         VARCHAR(50)     NOT NULL                COMMENT '学科名称（唯一）',
  `icon`         VARCHAR(50)     NOT NULL                COMMENT '学科图标（Emoji，必填）',
  `description`  VARCHAR(255)    NOT NULL                COMMENT '学科描述（必填）',
  `theme_color`  VARCHAR(20)     NOT NULL DEFAULT '#000000' COMMENT '主题颜色（预置色板）',
  `sort_order`   INT             NOT NULL DEFAULT 0      COMMENT '排序号（越小越靠前）',
  `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`  TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_subject_name` (`name`),
  KEY `idx_subject_sort` (`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学科表（=AI 面试方向）';

-- 阶段表（学科下一级挂载层级，题目挂在阶段下）
DROP TABLE IF EXISTS `stage`;
CREATE TABLE `stage` (
  `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `subject_id`   BIGINT UNSIGNED NOT NULL                COMMENT '所属学科（逻辑关联 subject.id）',
  `name`         VARCHAR(50)     NOT NULL                COMMENT '阶段名称',
  `icon`         VARCHAR(50)     NULL                    COMMENT '阶段图标（留空默认）',
  `sort_order`   INT             NOT NULL DEFAULT 0      COMMENT '排序号（越小越靠前）',
  `status`       TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 启用 / 0 禁用',
  `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`  TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stage_subject_name` (`subject_id`, `name`),
  KEY `idx_stage_subject` (`subject_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='阶段表';

-- B 站课程库表（独立维护；主学科可空 =「其他学科」兜底项）
DROP TABLE IF EXISTS `course`;
CREATE TABLE `course` (
  `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`             VARCHAR(100)    NOT NULL                COMMENT '课程名称',
  `cover_url`        VARCHAR(500)    NULL                    COMMENT '封面图片 URL（外链）',
  `duration_minutes` INT             NOT NULL DEFAULT 0      COMMENT '时长（分钟，展示层转 小时:分钟）',
  `source`           TINYINT         NOT NULL DEFAULT 1      COMMENT '来源：1 B站 / 2 其他',
  `link`             VARCHAR(500)    NULL                    COMMENT '课程链接',
  `bvid`             VARCHAR(20)     NULL                    COMMENT 'B 站 BV 号（唯一；非 B 站来源为空）',
  `subject_id`       BIGINT UNSIGNED NULL                    COMMENT '主学科（逻辑关联 subject.id；NULL =「其他学科」兜底项）',
  `sort_order`       INT             NULL                    COMMENT '展示排序号：批量导入按 Excel 行序写入；NULL = 非导入批次课程，排在导入批次之后（保持最新在前）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`      TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_course_bvid` (`bvid`),
  KEY `idx_course_subject` (`subject_id`),
  KEY `idx_course_source` (`source`),
  KEY `idx_course_sort` (`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='B站课程库';

-- 课程-学科 多学科关联表（A1 已确认多对多；主学科在 course.subject_id，本表存额外学科）
DROP TABLE IF EXISTS `course_subject`;
CREATE TABLE `course_subject` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `course_id`   BIGINT UNSIGNED NOT NULL                COMMENT '课程（逻辑关联 course.id）',
  `subject_id`  BIGINT UNSIGNED NOT NULL                COMMENT '学科（逻辑关联 subject.id）',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_course_subject` (`course_id`, `subject_id`),
  KEY `idx_course_subject_subject` (`subject_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='课程-学科多学科关联表';

-- 题库题目表（挂在阶段下，含审核/上下架状态流转）
DROP TABLE IF EXISTS `question`;
CREATE TABLE `question` (
  `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `stage_id`     BIGINT UNSIGNED NOT NULL                COMMENT '所属阶段（逻辑关联 stage.id）',
  `type`         TINYINT         NOT NULL                COMMENT '题型：1 单选 / 2 多选 / 3 判断 / 4 简答',
  `difficulty`   TINYINT         NOT NULL DEFAULT 2      COMMENT '难度：1 简单 / 2 中等 / 3 困难',
  `content`      TEXT            NOT NULL                COMMENT '题干',
  `answer`       TEXT            NULL                    COMMENT '答案：判断题存「正确/错误」文本；简答题存参考答案；单选/多选为空（正确项在 question_option）',
  `analysis`     TEXT            NULL                    COMMENT '解析',
  `tags`         VARCHAR(255)    NULL                    COMMENT '标签（逗号分隔；仅展示用，无筛选/统计需求）',
  `status`       TINYINT         NOT NULL DEFAULT 3      COMMENT '状态：1 已上架 / 2 已下架 / 3 待审核 / 4 草稿 / 5 已驳回（新增默认待审核，流转见需求 4.3.3；4 草稿为预留值，当前不启用）',
  `reject_reason` VARCHAR(255)    NULL                    COMMENT '驳回原因（审核不通过时写入；审核通过或重新提交审核时清空；D4-9）',
  `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`  TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_question_stage` (`stage_id`),
  KEY `idx_question_status` (`status`),
  KEY `idx_question_type_difficulty` (`type`, `difficulty`),
  KEY `idx_question_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题库题目表';

-- 题目选项表（单选/多选正确项标识；判断/简答无选项行）
DROP TABLE IF EXISTS `question_option`;
CREATE TABLE `question_option` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `question_id` BIGINT UNSIGNED NOT NULL                COMMENT '题目（逻辑关联 question.id）',
  `option_key`  VARCHAR(4)      NOT NULL                COMMENT '选项标识（A/B/C/D）',
  `option_text` VARCHAR(500)    NOT NULL                COMMENT '选项内容',
  `is_correct`  TINYINT         NOT NULL DEFAULT 0      COMMENT '是否正确答案：1 是 / 0 否（每题至少 1 个正确项，应用层校验）',
  `sort_order`  INT             NOT NULL DEFAULT 0      COMMENT '选项排序',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_question_option` (`question_id`, `option_key`),
  KEY `idx_question_option_qid` (`question_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题目选项表';

-- 面试题库表（按「方向=学科」归属；来源记录文档名文本，文件不入库）
DROP TABLE IF EXISTS `interview_question`;
CREATE TABLE `interview_question` (
  `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `subject_id`       BIGINT UNSIGNED NOT NULL                COMMENT '方向/学科（逻辑关联 subject.id）',
  `content`          TEXT            NOT NULL                COMMENT '题干',
  `reference_answer` TEXT            NULL                    COMMENT '参考答案（可留空）',
  `topic`            VARCHAR(50)     NULL                    COMMENT '主题（NULL=未分类；词表外主题亦可，标注区分）',
  `difficulty`       TINYINT         NOT NULL DEFAULT 2      COMMENT '难度：1 简单 / 2 中等 / 3 困难（默认中等）',
  `tags`             VARCHAR(255)    NULL                    COMMENT '标签（逗号分隔）',
  `source_type`      TINYINT         NOT NULL DEFAULT 2      COMMENT '来源：1 知识库文档解析（历史值，不再产生）/ 2 手工录入 / 3 手动导入（Excel）',
  `source_doc_name`  VARCHAR(255)    NULL                    COMMENT '来源文档名（Excel 文件名；文件不入库，仅留存名称）',
  `source_seq`       INT             NULL                    COMMENT '来源文档内第 N 题（Excel 为该题的数据行序号，表头不计、从 1 开始）',
  `status`           TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 已上架 / 2 已下架（AI 面试出题仅取已上架）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`      TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_interview_question_subject_status` (`subject_id`, `status`),
  KEY `idx_interview_question_topic` (`topic`),
  KEY `idx_interview_question_difficulty` (`difficulty`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面试题库表';

-- 面试题主题词表（系统配置的主题词表；词表外主题仍在 interview_question.topic 标注展示）
DROP TABLE IF EXISTS `interview_topic`;
CREATE TABLE `interview_topic` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `subject_id`  BIGINT UNSIGNED NULL                    COMMENT '所属方向（逻辑关联 subject.id；NULL=全局主题）',
  `name`        VARCHAR(50)     NOT NULL                COMMENT '主题名称（同方向内唯一，见 uk_interview_topic_subject_name；全局主题名由应用层校验）',
  `sort_order`  INT             NOT NULL DEFAULT 0      COMMENT '排序号',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_interview_topic_subject_name` (`subject_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面试题主题词表';

-- 学习路线表（单学科归属，引用课程库课程，顺序即学习顺序）
DROP TABLE IF EXISTS `learning_route`;
CREATE TABLE `learning_route` (
  `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`            VARCHAR(100)    NOT NULL                COMMENT '路线名称',
  `subject_id`      BIGINT UNSIGNED NOT NULL                COMMENT '关联学科（逻辑关联 subject.id，单学科）',
  `status`          TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 启用 / 0 禁用',
  `icon`            VARCHAR(50)     NULL                    COMMENT '路线图标',
  `target_education` VARCHAR(100)   NULL                    COMMENT '适合学历',
  `description`     TEXT            NULL                    COMMENT '路线描述',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`     TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_learning_route_subject` (`subject_id`),
  KEY `idx_learning_route_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学习路线表';

-- 路线-课程关联表（多对多，含学习顺序；跨学科补充课程也在此）
DROP TABLE IF EXISTS `route_course`;
CREATE TABLE `route_course` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `route_id`    BIGINT UNSIGNED NOT NULL                COMMENT '路线（逻辑关联 learning_route.id）',
  `course_id`   BIGINT UNSIGNED NOT NULL                COMMENT '课程（逻辑关联 course.id）',
  `sort_order`  INT             NOT NULL DEFAULT 0      COMMENT '课程在学习路线中的顺序（顺序即学习顺序）',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_route_course` (`route_id`, `course_id`),
  KEY `idx_route_course_course` (`course_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='路线-课程关联表';

-- 学员课程完成表（学员对路线内某课程的完成勾选，支撑「已学课程」统计）
DROP TABLE IF EXISTS `route_course_completion`;
CREATE TABLE `route_course_completion` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `student_id`     BIGINT UNSIGNED NOT NULL                COMMENT '学员（逻辑关联 student.id）',
  `route_course_id` BIGINT UNSIGNED NOT NULL               COMMENT '路线课程（逻辑关联 route_course.id）',
  `completed_at`   DATETIME        NOT NULL                COMMENT '完成时间（UTC）',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`    TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_route_course_completion` (`student_id`, `route_course_id`),
  KEY `idx_route_course_completion_student` (`student_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学员课程完成表';

-- ============================================================
-- 三、学习训练（study）
-- ============================================================

-- 刷题作答明细表（已完成作答落库，未完成练习进度仅前端本地；统计/错题本/题目答题统计的事实来源）
DROP TABLE IF EXISTS `practice_record`;
CREATE TABLE `practice_record` (
  `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `student_id`       BIGINT UNSIGNED NOT NULL                COMMENT '学员（逻辑关联 student.id）',
  `question_id`      BIGINT UNSIGNED NOT NULL                COMMENT '题目（逻辑关联 question.id）',
  `mode`             TINYINT         NOT NULL DEFAULT 1      COMMENT '练习模式：1 顺序 / 2 随机',
  `is_correct`       TINYINT         NOT NULL DEFAULT 0      COMMENT '是否答对：1 对 / 0 错',
  `duration_seconds` INT             NULL                    COMMENT '该题已用时长（秒）',
  `practiced_at`     DATETIME        NOT NULL                COMMENT '作答时间（UTC）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`      TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_practice_record_student_time` (`student_id`, `practiced_at`),
  KEY `idx_practice_record_student_question` (`student_id`, `question_id`),
  KEY `idx_practice_record_question` (`question_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='刷题作答明细表';

-- 错题本表（每人每题一条；错误等级由 error_count 推导，掌握由 corrected_count≥3 自动标记）
DROP TABLE IF EXISTS `wrong_question`;
CREATE TABLE `wrong_question` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `student_id`     BIGINT UNSIGNED NOT NULL                COMMENT '学员（逻辑关联 student.id）',
  `question_id`    BIGINT UNSIGNED NOT NULL                COMMENT '题目（逻辑关联 question.id）',
  `error_count`    INT             NOT NULL DEFAULT 1      COMMENT '错误次数（≥3 高频 / =2 多次 / <2 偶尔，查询时推导等级）',
  `corrected_count` INT            NOT NULL DEFAULT 0      COMMENT '已纠正次数（连续答对 +1，达 3 自动置为已掌握）',
  `status`         TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 待复习 / 2 已掌握',
  `last_wrong_at`  DATETIME        NULL                    COMMENT '最近答错时间（UTC，列表倒序排序）',
  `last_answer`    TEXT            NULL                    COMMENT '最近一次错误作答快照（D4-8；简答为文本、客观题为选项标识，支撑错题浏览「你的答案」）',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次入错题本时间（UTC）',
  `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`    TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除（「移除」=逻辑删除；再次答错时恢复 delete_flag=0 复用本行，避免唯一键冲突）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wrong_question` (`student_id`, `question_id`),
  KEY `idx_wrong_question_student_status` (`student_id`, `status`),
  KEY `idx_wrong_question_last_wrong` (`student_id`, `last_wrong_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='错题本表';

-- ============================================================
-- 四、AI 面试（interview）
-- ============================================================

-- 面试记录表（仅已完成会话落库；未完成会话仅前端本地）
DROP TABLE IF EXISTS `interview_record`;
CREATE TABLE `interview_record` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `student_id`    BIGINT UNSIGNED NOT NULL                COMMENT '学员（逻辑关联 student.id）',
  `subject_id`    BIGINT UNSIGNED NOT NULL                COMMENT '面试方向（逻辑关联 subject.id）',
  `difficulty`    TINYINT         NOT NULL                COMMENT '难度：1 简单 / 2 中等 / 3 困难',
  `question_count` INT            NOT NULL                COMMENT '题数（3/5/8/10/15）',
  `overall_score` DECIMAL(3,1)    NULL                    COMMENT '综合评分（平均分 0.0-10.0）',
  `total_duration` INT            NULL                    COMMENT '累计时长（秒）',
  `started_at`    DATETIME        NOT NULL                COMMENT '开始时间（UTC）',
  `completed_at`  DATETIME        NOT NULL                COMMENT '完成时间（UTC）',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`   TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_interview_record_student_time` (`student_id`, `created_at`),
  KEY `idx_interview_record_subject` (`subject_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI面试记录表';

-- 面试逐题评分表（逐题评分落库；题干快照支撑「查看面试回放」不受原题修改影响）
DROP TABLE IF EXISTS `interview_question_score`;
CREATE TABLE `interview_question_score` (
  `id`                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `interview_record_id` BIGINT UNSIGNED NOT NULL             COMMENT '面试记录（逻辑关联 interview_record.id）',
  `question_order`     INT             NOT NULL                COMMENT '第 N 题（1 起）',
  `question_id`        BIGINT UNSIGNED NULL                    COMMENT '面试题（逻辑关联 interview_question.id，可空=快照题）',
  `question_text`      TEXT            NOT NULL                COMMENT '题干快照（回放展示用）',
  `student_answer`     TEXT            NULL                    COMMENT '学员作答内容',
  `score`              DECIMAL(3,1)    NOT NULL                COMMENT '本题得分 0.0-10.0',
  `ai_feedback`        TEXT            NULL                    COMMENT 'AI 评分理由/批改反馈',
  `created_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`        TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_interview_score_record` (`interview_record_id`, `question_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面试逐题评分表';

-- 面试报告表（AI 生成的报告内容，与面试记录 1:1）
DROP TABLE IF EXISTS `interview_report`;
CREATE TABLE `interview_report` (
  `id`                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `interview_record_id`  BIGINT UNSIGNED NOT NULL                COMMENT '面试记录（逻辑关联 interview_record.id，唯一）',
  `radar_json`           TEXT            NULL                    COMMENT '6 维能力分析（JSON）',
  `strengths`            TEXT            NULL                    COMMENT '优点',
  `weaknesses`           TEXT            NULL                    COMMENT '缺点',
  `suggestions`          TEXT            NULL                    COMMENT '改进建议',
  `improvement_cards_json` TEXT          NULL                    COMMENT '3 张能力提升卡（推荐题目/推荐课程/推荐再次面试，JSON）',
  `created_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`          TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_interview_report_record` (`interview_record_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI面试报告表';

-- ============================================================
-- 五、系统管理（system）
-- ============================================================

-- 后台用户表（管理端内部账号；内置超级管理员唯一且不可增删改角色）
DROP TABLE IF EXISTS `admin_user`;
CREATE TABLE `admin_user` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username`      VARCHAR(50)     NOT NULL                COMMENT '用户名（登录账号，唯一）',
  `password_hash` VARCHAR(100)    NOT NULL                COMMENT '密码哈希（BCrypt）',
  `mobile`        VARCHAR(11)     NULL                    COMMENT '手机号（唯一；常规用户必填，内置超级管理员部署时配置）',
  `email`         VARCHAR(100)    NULL                    COMMENT '邮箱（选填）',
  `avatar`        VARCHAR(500)    NULL                    COMMENT '头像 URL（MinIO 直链；为空时前端以用户名首字占位）',
  `role_id`       BIGINT UNSIGNED NOT NULL                COMMENT '角色（逻辑关联 role.id，单角色下拉单选）',
  `status`        TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1 已启用 / 0 已禁用',
  `is_builtin`    TINYINT         NOT NULL DEFAULT 0      COMMENT '是否内置账号：1 是（超级管理员，不可删除/不可改角色）/ 0 否',
  `last_login_at` DATETIME        NULL                    COMMENT '最后登录时间（UTC）',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag`   TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_user_username` (`username`),
  UNIQUE KEY `uk_admin_user_mobile` (`mobile`),
  KEY `idx_admin_user_role` (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='后台用户表';

-- 角色表（预置 3 角色；可新增，角色下有用户时禁止删除，应用层校验）
DROP TABLE IF EXISTS `role`;
CREATE TABLE `role` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`        VARCHAR(50)     NOT NULL                COMMENT '角色名称',
  `code`        VARCHAR(50)     NOT NULL                COMMENT '角色编码（唯一）',
  `description` VARCHAR(255)    NULL                    COMMENT '角色描述',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';

-- 权限表（权限树 9 组 33 项明细，D4-5 定稿 34 项；阶段 11 删除 interviewbank:upload 后为 33 项，D4-17；组节点与权限点两级）
DROP TABLE IF EXISTS `permission`;
CREATE TABLE `permission` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `parent_id`  BIGINT UNSIGNED NULL                    COMMENT '父节点（逻辑关联 permission.id；NULL=根/组节点）',
  `name`       VARCHAR(50)     NOT NULL                COMMENT '名称（组名或权限点名）',
  `code`       VARCHAR(100)    NOT NULL                COMMENT '权限编码（唯一，如 question:view）',
  `type`       TINYINT         NOT NULL                COMMENT '类型：1 组（菜单级）/ 2 操作点',
  `sort_order` INT             NOT NULL DEFAULT 0      COMMENT '排序号',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  `delete_flag` TINYINT        NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_permission_code` (`code`),
  KEY `idx_permission_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限表（权限树）';

-- 角色-权限关联表（编辑权限=全量覆盖：物理删除旧关联后插入新关联）
DROP TABLE IF EXISTS `role_permission`;
CREATE TABLE `role_permission` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `role_id`       BIGINT UNSIGNED NOT NULL                COMMENT '角色（逻辑关联 role.id）',
  `permission_id` BIGINT UNSIGNED NOT NULL                COMMENT '权限（逻辑关联 permission.id）',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_permission` (`role_id`, `permission_id`),
  KEY `idx_role_permission_permission` (`permission_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-权限关联表（物理增删，无 delete_flag）';

-- 操作日志表（审计日志：无 delete_flag，清空=物理删除；行级删除不做逻辑删除）
DROP TABLE IF EXISTS `operation_log`;
CREATE TABLE `operation_log` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`     BIGINT UNSIGNED NOT NULL                COMMENT '操作用户（逻辑关联 admin_user.id）',
  `username`    VARCHAR(50)     NOT NULL                COMMENT '用户名快照（用户改名/删除后仍可追溯）',
  `action`      VARCHAR(50)     NOT NULL                COMMENT '操作类型：登录/登出/新增/修改/删除/禁用启用/导出/其他',
  `target_type` VARCHAR(50)     NOT NULL                COMMENT '操作对象类型（中文枚举：后台用户/角色/权限/系统设置/操作日志/登录会话/学科/阶段/课程/学习路线/题目/面试题/学员）',
  `target_name` VARCHAR(255)    NOT NULL                COMMENT '操作对象描述（如题目题干/课程名/学员昵称）',
  `ip`          VARCHAR(64)     NOT NULL                COMMENT 'IP 地址',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间（UTC）',
  PRIMARY KEY (`id`),
  KEY `idx_operation_log_user` (`user_id`),
  KEY `idx_operation_log_time` (`created_at`),
  KEY `idx_operation_log_action` (`action`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='操作日志表（审计日志，清空=硬删除）';

-- 系统设置表（key-value：基本信息设置 + 后续配置项）
DROP TABLE IF EXISTS `system_setting`;
CREATE TABLE `system_setting` (
  `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `config_key`   VARCHAR(50)     NOT NULL                COMMENT '配置键（唯一）',
  `config_value` TEXT            NULL                    COMMENT '配置值（文本/JSON）',
  `remark`       VARCHAR(255)    NULL                    COMMENT '说明',
  `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
  `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_setting_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统设置表（key-value）';

-- ============================================================
-- 六、种子数据
-- ============================================================

-- 6.1 学科（8 个 AI 学科，需求 3.8.1；图标为主题占位值，可在管理端修改）
INSERT INTO `subject` (`id`, `name`, `icon`, `description`, `theme_color`, `sort_order`) VALUES
  (1, 'AI应用与智能体开发', '🤖', 'AI 应用与智能体开发方向（默认）', '#000000', 1),
  (2, 'AI大模型开发',       '🧠', 'AI 大模型开发方向',           '#000000', 2),
  (3, 'AI具身智能机器人开发', '🦾', 'AI 具身智能机器人开发方向',   '#000000', 3),
  (4, 'AI嵌入式_机器人开发', '🛠️', 'AI 嵌入式机器人开发方向',     '#000000', 4),
  (5, 'AI测试',             '🧪', 'AI 测试方向',                 '#000000', 5),
  (6, 'AI运维',             '🚀', 'AI 运维方向',                 '#000000', 6),
  (7, 'AI视觉设计',         '🎨', 'AI 视觉设计方向',             '#000000', 7),
  (8, 'AI视频与短剧创作',   '🎬', 'AI 视频与短剧创作方向',       '#000000', 8);

-- 6.2 角色（预置 3 角色，需求 4.5.2；超级管理员为内置唯一账号）
INSERT INTO `role` (`id`, `name`, `code`, `description`) VALUES
  (1, '超级管理员', 'super_admin',      '系统内置唯一账号，拥有全部权限'),
  (2, '内容审核',   'content_reviewer', '只把关不生产：查看全部内容并审核题目，无增删改权限'),
  (3, '运营人员',   'operator',         '除系统管理、用户管理外的全部操作，含内容维护与学员管理，不具备审核权限');

-- 6.3 权限（权限树 9 组 33 项明细，D4-5 定稿 34 项：原 6 组 25 项 + A4 三新增组 9 项；
--     阶段 11 删除 interviewbank:upload（id 22），D4-17，id 号不复用、不重排）
-- 组节点（type=1，parent_id=NULL）
INSERT INTO `permission` (`id`, `parent_id`, `name`, `code`, `type`, `sort_order`) VALUES
  (1,  NULL, '学科管理',   'subject',      1, 1),
  (2,  NULL, '课程库',     'course',       1, 2),
  (3,  NULL, '题库管理',   'question',     1, 3),
  (4,  NULL, '面试题库管理','interviewbank',1, 4),
  (5,  NULL, '学习路线',   'route',        1, 5),
  (6,  NULL, '学员管理',   'student',      1, 6),
  (7,  NULL, '用户管理',   'user',         1, 7),
  (8,  NULL, '系统管理',   'system',       1, 8),
  (9,  NULL, '数据看板',   'dashboard',    1, 9);

-- 操作点（type=2；9 组 33 项 = 原 6 组 25 项 + A4 三新增组 9 项 − 1，D4-5 定稿 34 项、D4-17 删除 interviewbank:upload）
INSERT INTO `permission` (`id`, `parent_id`, `name`, `code`, `type`, `sort_order`) VALUES
  -- 题库管理（7）
  (11, 3, '查看', 'question:view',   2, 1),
  (12, 3, '新增', 'question:add',    2, 2),
  (13, 3, '编辑', 'question:edit',   2, 3),
  (14, 3, '删除', 'question:delete', 2, 4),
  (15, 3, '导入', 'question:import', 2, 5),
  (16, 3, '导出', 'question:export', 2, 6),
  (17, 3, '审核', 'question:audit',  2, 7),
  -- 面试题库管理（4；id 22「上传 interviewbank:upload」已随 A-I06/A-I14 下线删除，D4-17，号不复用）
  (21, 4, '查看',      'interviewbank:view',        2, 1),
  (23, 4, '编辑',      'interviewbank:edit',        2, 2),
  (24, 4, '删除',      'interviewbank:delete',      2, 3),
  (25, 4, '检索测试',  'interviewbank:search_test', 2, 4),
  -- 用户管理（4）
  (31, 7, '查看', 'user:view',    2, 1),
  (32, 7, '新增', 'user:add',     2, 2),
  (33, 7, '编辑', 'user:edit',    2, 3),
  (34, 7, '禁用', 'user:disable', 2, 4),
  -- 学习路线（4）
  (41, 5, '查看', 'route:view',   2, 1),
  (42, 5, '新增', 'route:add',    2, 2),
  (43, 5, '编辑', 'route:edit',   2, 3),
  (44, 5, '删除', 'route:delete', 2, 4),
  -- 学员管理（3）
  (51, 6, '查看', 'student:view',   2, 1),
  (52, 6, '编辑', 'student:edit',   2, 2),
  (53, 6, '删除', 'student:delete', 2, 3),
  -- 系统管理（2）
  (61, 8, '日志查看', 'system:log_view', 2, 1),
  (62, 8, '系统设置', 'system:setting',  2, 2),
  -- 学科管理（4，D4-5；阶段管理随学科权限点）
  (71, 1, '查看', 'subject:view',   2, 1),
  (72, 1, '新增', 'subject:add',    2, 2),
  (73, 1, '编辑', 'subject:edit',   2, 3),
  (74, 1, '删除', 'subject:delete', 2, 4),
  -- 课程库（4，D4-5）
  (75, 2, '查看', 'course:view',   2, 1),
  (76, 2, '新增', 'course:add',    2, 2),
  (77, 2, '编辑', 'course:edit',   2, 3),
  (78, 2, '删除', 'course:delete', 2, 4),
  -- 数据看板（1，D4-5）
  (79, 9, '查看', 'dashboard:view', 2, 1);

-- 6.4 角色-权限授权（按需求 4.5.2 预置角色说明映射的种子默认值，可在角色管理中调整）
-- 超级管理员：全部权限（9 组 + 33 项）
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 1, `id` FROM `permission`;
-- 内容审核：查看全部内容并审核题目（无增删改）：学科/课程库/题库(查看+审核)/面试题库/学习路线/学员管理/系统管理(日志)/数据看板
INSERT INTO `role_permission` (`role_id`, `permission_id`) VALUES
  (2, 1), (2, 2), (2, 3), (2, 11), (2, 17), (2, 4), (2, 21), (2, 5), (2, 41),
  (2, 6), (2, 51), (2, 8), (2, 61), (2, 9),
  (2, 71), (2, 75), (2, 79);
-- 运营人员：除系统管理、用户管理与题目审核外的全部操作 + 内容维护与学员管理
-- 注意：需同时排除组节点本身（组节点 code 无冒号）：「系统管理」'system'、「用户管理」'user'，
--       否则运营人员会被授予对应分组权限（用户管理属后台账号管理，不归运营）
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 3, `id` FROM `permission`
WHERE `code` NOT LIKE 'system:%' AND `code` <> 'system'
  AND `code` NOT LIKE 'user:%'   AND `code` <> 'user'
  AND `code` <> 'question:audit';

-- 6.5 系统设置（基本信息设置，需求 4.5.4；初始为空值，管理端填写）
INSERT INTO `system_setting` (`config_key`, `config_value`, `remark`) VALUES
  ('site_name',         '云枢智学', '平台名称'),
  ('site_description',  NULL,      '平台描述'),
  ('logo_url',          NULL,      'Logo 图片 URL'),
  ('default_avatar',    NULL,      '默认头像 URL（用户未设置头像时显示）');

-- 6.6 内置超级管理员（密码哈希为占位符：部署初始化时由初始化程序重置为默认密码并生成有效哈希，
--     需求 4.5.1「重置为默认密码」。切勿直接使用占位哈希登录）
INSERT INTO `admin_user` (`id`, `username`, `password_hash`, `mobile`, `email`, `role_id`, `status`, `is_builtin`) VALUES
  (1, 'admin', '$2a$10$CHANGE_ME_CHANGE_ME_CHANGE_ME_CHANGE_ME', NULL, NULL, 1, 1, 1);
