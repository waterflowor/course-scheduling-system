# 高校排课系统

项目基于 lhd 的 TAMS 开源项目改编，原有版权与 MIT 许可见 [LICENSE](LICENSE)。新增教务工作台覆盖学期校历、教学任务书、排课批次、课表发布和调课审批。

## 本地启动

需要 MySQL 8.0、JDK 8、Maven，以及适配 Vue CLI 4 的 Node.js 和 Yarn。使用空数据库初始化，历史排课数据需先迁移并补齐班级信息。

1. 新建数据库，依次执行 `db/init_ddl.sql` 和 `db/init_dml.sql`。后端支持 `TAMS_DB_URL`、`TAMS_DB_USER` 和 `TAMS_DB_PASSWORD` 连接配置。
2. 在项目根目录，本地演示用 PowerShell 设置 `$env:CAMPUS_DEMO_LOGIN='true'`，再运行 `mvn -f tams-server/pom.xml spring-boot:run`。后端端口为 12010。
3. 另开终端进入 `tams-web`，运行 `yarn install` 和 `yarn serve`，访问 `http://localhost:12011`。若锁文件中的淘宝镜像证书过期，可改用 npm install --legacy-peer-deps 和 npm run serve。

## 演示流程

1. 用排课员角色录入教师、课程、班级和教室，填写班级学院与人数、教室编号与容量，再创建学期。
2. 用同一学院的教学秘书角色填写任务书，或下载项目模板后从 Excel 导入。教学周按学期开始日期起每七天计算，Excel 的星期列用 1 到 7 表示周一到周日，多天以逗号分隔。
3. 用排课员角色审核任务书，创建批次，选择任务书、候选时段和教室。自动排课按总学时降序尝试。同一任务的重复课次使用同一组时段和教室。可以查看未排原因、调整或撤销草案，再发布课表。
4. 用教师角色和教师 ID 查看本人课表并申请调课。审批通过时重查冲突，在同一个事务内作废旧记录并新增记录。教学秘书可查看本院的处理结果。
5. 用系统管理员角色查看最近 500 条操作日志。

## 学校接入

- 实现 `CampusIdentity` Spring Bean，将学校认证结果映射为用户标识、角色、学院与教师 ID。仅本地演示环境启用 `CAMPUS_DEMO_LOGIN`。
- 实现排序优先级高于默认实现的 `CampusExcel` Spring Bean，可替换任务书导入、模板下载和课表导出。
- 学校认证、正式 Excel 模板和规格所列性能目标需要联调与验收。
