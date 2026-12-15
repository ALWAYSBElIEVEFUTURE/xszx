-- 管理端顶栏自定义头像：为 admin_user 增加 avatar 列
-- 依据：用户追加需求“管理后台顶栏头像支持自定义”；历史库需先执行本迁移
ALTER TABLE `admin_user`
  ADD COLUMN `avatar` VARCHAR(500) NULL COMMENT '头像 URL（MinIO 直链；为空时前端以用户名首字占位）' AFTER `email`;
