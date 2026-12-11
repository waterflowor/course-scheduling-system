<template>
  <section class="campus" v-loading="loading">
    <header class="workspace-header">
      <div><h1>高校排课系统</h1><p v-if="user">{{ roles[user.role] }}<span v-if="user.college"> · {{ user.college }}</span></p></div>
      <el-button v-if="user" size="small" @click="logout">退出会话</el-button>
    </header>
    <el-card v-if="!user" class="sign-in" shadow="never">
      <p>由学校认证进入，或在本地启用演示登录后选择角色。</p>
      <el-form label-width="82px">
        <el-form-item label="演示角色"><el-select v-model="login.role"><el-option v-for="(label, key) in roles" :key="key" :value="key" :label="label" /></el-select></el-form-item>
        <el-form-item v-if="login.role === 'SECRETARY'" label="所属学院"><el-input v-model="login.college" /></el-form-item>
        <el-form-item v-if="login.role === 'TEACHER'" label="教师 ID"><el-input v-model="login.teacherId" /></el-form-item>
        <el-form-item><el-button type="primary" @click="signIn">进入演示</el-button></el-form-item>
      </el-form>
    </el-card>
    <el-tabs v-else v-model="tab" @tab-click="refresh">
      <el-tab-pane v-if="scheduler" label="学期校历" name="terms">
        <el-button type="primary" size="small" @click="open('term')">新增学期</el-button>
        <el-table :data="terms" row-key="id">
          <el-table-column prop="code" label="学期编号" /><el-table-column prop="name" label="学期名称" />
          <el-table-column prop="start_date" label="开始日期" /><el-table-column prop="end_date" label="结束日期" />
          <el-table-column label="操作" width="150"><template slot-scope="{row}"><el-button type="text" @click="open('term', row)">编辑</el-button><el-button type="text" @click="removeTerm(row)">删除</el-button></template></el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="scheduler || secretary" label="教学任务书" name="tasks">
        <div class="toolbar">
          <el-select v-model="termId" placeholder="选择学期" @change="loadTasks"><el-option v-for="item in terms" :key="item.id" :label="item.name" :value="item.id" /></el-select>
          <el-button v-if="secretary" type="primary" :disabled="!termId" @click="open('task')">提交任务书</el-button>
          <el-button v-if="secretary" @click="download('tasks/template')">下载导入模板</el-button>
          <el-button v-if="secretary" :disabled="!termId" @click="$refs.taskFile.click()">导入 Excel</el-button>
          <input ref="taskFile" type="file" accept=".xlsx,.xls" hidden @change="importTasks">
        </div>
        <el-table :data="tasks" row-key="id">
          <el-table-column prop="course_name" label="课程" /><el-table-column prop="teacher_name" label="教师" />
          <el-table-column prop="classes_name" label="班级" /><el-table-column prop="college" label="学院" />
          <el-table-column prop="total_hours" label="总学时" width="90" />
          <el-table-column label="状态" width="100"><template slot-scope="{row}">{{ statusNames[row.status] }}</template></el-table-column>
          <el-table-column prop="review_note" label="审核意见" show-overflow-tooltip />
          <el-table-column label="操作" width="150"><template slot-scope="{row}">
            <template v-if="scheduler && row.status === 'SUBMITTED'"><el-button type="text" @click="review('tasks', row, true)">通过</el-button><el-button type="text" @click="review('tasks', row, false)">退回</el-button></template>
            <el-button v-if="secretary && row.status === 'RETURNED'" type="text" @click="open('task', row)">修改重提</el-button>
          </template></el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="scheduler" label="排课批次" name="batches">
        <div class="toolbar">
          <el-select v-model="batchId" placeholder="选择排课批次" @change="loadBatch"><el-option v-for="item in batches" :key="item.id" :label="item.term_name + ' · ' + statusNames[item.status]" :value="item.id" /></el-select>
          <el-button @click="open('batch')">创建批次</el-button>
          <el-button v-if="draftBatch" type="primary" @click="generate">自动排课／续排</el-button>
          <el-button v-if="draftBatch" :disabled="!drafts.length" @click="publish">发布课表</el-button>
        </div>
        <el-table :data="batchTasks" row-key="id" empty-text="选择批次查看任务及排课结果">
          <el-table-column prop="course_name" label="课程" /><el-table-column prop="classes_name" label="班级" />
          <el-table-column prop="scheduled_count" label="已排课次" width="100" />
          <el-table-column prop="failure_reason" label="未排原因" />
          <el-table-column v-if="draftBatch" label="操作" width="180"><template slot-scope="{row}"><el-button v-if="Number(row.scheduled_count)" type="text" @click="clearDraft(row)">撤销该任务草案</el-button><el-button v-else type="text" @click="open('manual', row)">手工安排</el-button></template></el-table-column>
        </el-table>
        <h2>批次课表</h2>
        <el-table :data="drafts" row-key="id" max-height="460">
          <el-table-column v-for="column in normalColumns" :key="column.key" :prop="column.key" :label="column.label" />
          <el-table-column v-if="draftBatch" label="操作" width="100"><template slot-scope="{row}"><el-button type="text" @click="open('placement', row)">调整</el-button></template></el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="user.role !== 'ADMIN'" label="已发布课表" name="records">
        <div class="toolbar">
          <el-select v-for="field in filterFields" :key="field.key" v-model="filters[field.key]" clearable filterable :placeholder="field.label" @change="loadRecords">
            <el-option v-for="item in options[field.options]" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
          <el-date-picker v-model="filters.from" type="date" value-format="yyyy-MM-dd" placeholder="起始日期" @change="loadRecords" />
          <el-date-picker v-model="filters.to" type="date" value-format="yyyy-MM-dd" placeholder="结束日期" @change="loadRecords" />
          <el-button @click="download('records/export', filters)">导出 Excel</el-button>
        </div>
        <el-table :data="records" row-key="id">
          <el-table-column v-for="column in normalColumns" :key="column.key" :prop="column.key" :label="column.label" />
          <el-table-column v-if="user.role === 'TEACHER'" label="操作" width="100"><template slot-scope="{row}"><el-button type="text" @click="open('change', row)">申请调课</el-button></template></el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="user.role !== 'ADMIN'" label="调课申请" name="changes">
        <el-table :data="changes" row-key="id">
          <el-table-column prop="course_name" label="课程" /><el-table-column prop="original_date" label="原上课日期" />
          <el-table-column prop="new_date" label="期望日期" /><el-table-column prop="new_attend_time" label="期望时间" />
          <el-table-column prop="new_classroom_name" label="期望教室" /><el-table-column prop="reason" label="原因" show-overflow-tooltip />
          <el-table-column label="状态"><template slot-scope="{row}">{{ statusNames[row.status] }}</template></el-table-column>
          <el-table-column prop="review_note" label="审批意见" show-overflow-tooltip />
          <el-table-column v-if="scheduler" label="操作" width="120"><template slot-scope="{row}"><template v-if="row.status === 'PENDING'"><el-button type="text" @click="review('changes', row, true)">通过</el-button><el-button type="text" @click="review('changes', row, false)">驳回</el-button></template></template></el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane v-if="user.role === 'ADMIN'" label="操作日志" name="audit">
        <el-table :data="audit" row-key="id"><el-table-column prop="actor" label="操作人" /><el-table-column prop="action" label="操作" /><el-table-column prop="target_id" label="目标 ID" /><el-table-column prop="created_at" label="发生时间" /></el-table>
      </el-tab-pane>
    </el-tabs>
    <el-dialog :visible.sync="dialogVisible" :title="dialogTitles[dialog]" width="540px" :close-on-click-modal="false">
      <el-form :model="form" label-width="110px" @submit.native.prevent>
        <el-form-item v-for="field in activeFields" :key="field.key" :label="field.label">
          <el-select v-if="field.options" v-model="form[field.key]" :multiple="!!field.multiple" filterable @change="field.key === 'termId' ? batchOptions() : null">
            <el-option v-for="item in options[field.options]" :key="item.id" :value="item.id" :label="item.name" />
          </el-select>
          <el-date-picker v-else-if="field.type === 'date'" v-model="form[field.key]" type="date" value-format="yyyy-MM-dd" />
          <el-time-picker v-else-if="field.type === 'time'" v-model="form[field.key]" format="HH:mm" value-format="HH:mm:ss" />
          <el-input-number v-else-if="field.type === 'number'" v-model="form[field.key]" :min="field.min || 1" :max="field.max || 99999" :precision="field.precision || 0" />
          <el-input v-else v-model="form[field.key]" :placeholder="field.placeholder" :type="field.type || 'text'" />
        </el-form-item>
      </el-form>
      <el-alert v-if="conflictMessage" :title="conflictMessage" type="error" :closable="false" show-icon />
      <span slot="footer"><el-button @click="dialogVisible = false">取消</el-button><el-button type="primary" :loading="loading" @click="save">确定</el-button></span>
    </el-dialog>
  </section>
</template>

<script>
import { campus, campusDownload } from '@/api/campus'
import { axios } from '@/util/request'

const course = { key: 'courseId', label: '课程', options: 'course' }
const teacher = { key: 'teacherId', label: '教师', options: 'teacher' }
const classes = { key: 'classesId', label: '班级', options: 'classes' }
const room = { key: 'classroomId', label: '教室', options: 'classroom' }
const fields = {
  term: [{ key: 'code', label: '学期编号' }, { key: 'name', label: '学期名称' }, { key: 'startDate', label: '开始日期', type: 'date' }, { key: 'endDate', label: '结束日期', type: 'date' }],
  task: [course, teacher, classes, { key: 'totalHours', label: '总学时', type: 'number', min: 0.1, precision: 1 }, { key: 'duration', label: '单次课时（分钟）', type: 'number', max: 240 }, { key: 'firstWeek', label: '起始周', type: 'number' }, { key: 'lastWeek', label: '结束周', type: 'number' }, { key: 'weekdays', label: '上课星期', options: 'weekdays', multiple: true }, { key: 'teachingMode', label: '授课方式' }],
  batch: [{ key: 'termId', label: '学期', options: 'terms' }, { key: 'taskIds', label: '已通过任务书', options: 'approved', multiple: true }, { key: 'classroomIds', label: '候选教室', options: 'classroom', multiple: true }, { key: 'slotStarts', label: '候选开始时间', placeholder: '08:00, 09:45, 14:00' }],
  placement: [{ key: 'date', label: '上课日期', type: 'date' }, { key: 'attendTime', label: '开始时间', type: 'time' }, room],
  manual: [{ key: 'attendTime', label: '开始时间', type: 'time' }, room],
  change: [{ key: 'newDate', label: '期望日期', type: 'date' }, { key: 'newAttendTime', label: '期望时间', type: 'time' }, { ...room, key: 'newClassroomId' }, { key: 'reason', label: '调课原因', type: 'textarea' }]
}

export default {
  name: 'CampusWorkspace',
  data () {
    return {
      user: null,
      loading: false,
      tab: 'records',
      termId: '',
      batchId: '',
      terms: [],
      tasks: [],
      batches: [],
      batchTasks: [],
      drafts: [],
      records: [],
      changes: [],
      audit: [],
      roles: { SCHEDULER: '教务处排课员', SECRETARY: '学院教学秘书', TEACHER: '任课教师', ADMIN: '系统管理员' },
      statusNames: { SUBMITTED: '待审核', RETURNED: '已退回', PENDING: '待审批', DRAFT: '草案', PUBLISHED: '已发布', APPROVED: '已通过', REJECTED: '已驳回' },
      login: { role: 'SCHEDULER', college: '', teacherId: '' },
      options: { course: [], teacher: [], classes: [], classroom: [], terms: [], approved: [], weekdays: [...'一二三四五六日'].map((name, index) => ({ id: index + 1, name: '周' + name })) },
      filters: { courseId: '', teacherId: '', classesId: '', classroomId: '', from: '', to: '' },
      filterFields: [classes, teacher, room, course],
      normalColumns: [{ key: 'date', label: '上课日期' }, { key: 'attend_time', label: '开始时间' }, { key: 'finish_time', label: '结束时间' }, { key: 'course_name', label: '课程' }, { key: 'teacher_name', label: '教师' }, { key: 'classes_name', label: '班级' }, { key: 'classroom_name', label: '教室' }],
      dialog: '',
      dialogVisible: false,
      form: {},
      selected: null,
      conflictMessage: '',
      dialogTitles: { term: '学期校历', task: '教学任务书', batch: '创建排课批次', placement: '调整草案', manual: '手工安排', change: '提交调课申请' }
    }
  },
  computed: {
    scheduler () { return this.user && this.user.role === 'SCHEDULER' },
    secretary () { return this.user && this.user.role === 'SECRETARY' },
    draftBatch () { return this.batches.some(item => item.id === this.batchId && item.status === 'DRAFT') },
    activeFields () { return fields[this.dialog] || [] }
  },
  created () { campus('get', 'session/me').then(this.enter).catch(() => {}) },
  methods: {
    async enter (user) {
      this.user = user
      this.$root.$emit('campus-session')
      this.tab = this.scheduler ? 'terms' : (this.secretary ? 'tasks' : (user.role === 'ADMIN' ? 'audit' : 'records'))
      this.filters = { courseId: '', teacherId: '', classesId: '', classroomId: '', from: '', to: '' }
      await this.run(async () => {
        await Promise.all([this.loadTerms(), ...['course', 'teacher', 'classes', 'classroom'].map(async key => {
          this.options[key] = (await axios.get(key + '/list/ref')).data
        })])
        await this.refresh()
      })
    },
    signIn () { this.run(async () => this.enter(await campus('post', 'session/demo', null, this.login))) },
    logout () { this.run(async () => { await campus('post', 'session/logout'); this.user = null; this.$root.$emit('campus-session') }) },
    async run (action) {
      this.loading = true
      this.conflictMessage = ''
      try { await action() } catch (error) {
        const conflicts = Array.isArray(error.data) ? error.data : []
        const detail = conflicts.map(item => item.date + ' ' + item.attendTime + '（约束 ' + item.constraints.join('、') + '）').join('；')
        if (this.dialogVisible) this.conflictMessage = [error.msg || error.message || '操作失败', detail].filter(Boolean).join('。')
        else this.$message.error(detail || error.msg || error.message || '操作失败')
      } finally { this.loading = false }
    },
    async loadTerms () {
      this.terms = await campus('get', 'terms')
      this.options.terms = this.terms
      if (!this.terms.some(item => item.id === this.termId)) this.termId = this.terms.length ? this.terms[0].id : ''
    },
    async loadTasks () { this.tasks = this.termId ? await campus('get', 'terms/' + this.termId + '/tasks') : [] },
    async loadBatches () {
      this.batches = await campus('get', 'batches')
      if (!this.batchId && this.batches.length) this.batchId = this.batches[0].id
      await this.loadBatch()
    },
    async loadBatch () {
      if (!this.batchId) return
      [this.batchTasks, this.drafts] = await Promise.all([campus('get', 'batches/' + this.batchId + '/tasks'), campus('get', 'records', null, { batchId: this.batchId })])
    },
    async loadRecords () { this.records = await campus('get', 'records', null, this.filters) },
    async refresh () {
      switch (this.tab) {
        case 'terms': await this.loadTerms(); break
        case 'tasks': await this.loadTasks(); break
        case 'batches': await this.loadBatches(); break
        case 'records': await this.loadRecords(); break
        case 'changes': this.changes = await campus('get', 'changes'); break
        case 'audit': this.audit = await campus('get', 'audit'); break
      }
    },
    open (type, row) {
      this.dialog = type
      this.selected = row || null
      this.conflictMessage = ''
      if (type === 'term') this.form = row ? { name: row.name, code: row.code, startDate: row.start_date, endDate: row.end_date } : {}
      if (type === 'task') this.form = row ? { courseId: row.course_id, teacherId: row.teacher_id, classesId: row.classes_id, totalHours: row.total_hours, duration: row.duration, firstWeek: row.first_week, lastWeek: row.last_week, weekdays: row.weekdays.split(',').map(Number), teachingMode: row.teaching_mode } : { duration: 90, totalHours: 32, firstWeek: 1, lastWeek: 16, weekdays: [1], teachingMode: '面授' }
      if (type === 'batch') {
        this.form = { termId: this.termId, taskIds: [], classroomIds: [], slotStarts: '08:00, 09:45, 14:00, 15:45' }
        this.run(this.batchOptions)
      }
      if (type === 'placement') this.form = { date: row.date, attendTime: row.attend_time, classroomId: row.classroom_id }
      if (type === 'manual') this.form = { attendTime: '08:00:00', classroomId: null }
      if (type === 'change') this.form = { newDate: row.date, newAttendTime: row.attend_time, newClassroomId: row.classroom_id, reason: '' }
      this.dialogVisible = true
    },
    async batchOptions () {
      this.form.taskIds = []
      const tasks = this.form.termId ? await campus('get', 'terms/' + this.form.termId + '/tasks') : []
      this.options.approved = tasks.filter(item => item.status === 'APPROVED').map(item => ({ id: item.id, name: item.course_name + ' · ' + item.classes_name }))
    },
    save () {
      this.run(async () => {
        const id = this.selected && this.selected.id
        const body = { ...this.form }
        if (this.dialog === 'term') await campus(id ? 'put' : 'post', id ? 'terms/' + id : 'terms', body)
        if (this.dialog === 'task') await campus(id ? 'put' : 'post', id ? 'tasks/' + id : 'terms/' + this.termId + '/tasks', { ...body, termId: this.termId })
        if (this.dialog === 'batch') {
          const raw = (body.slotStarts || '').trim()
          const slots = raw ? raw.split(/[,，\s]+/) : []
          if (!slots.length || slots.some(slot => !/^([01]\d|2[0-3]):[0-5]\d$/.test(slot))) throw new Error('开始时间请使用 HH:mm 格式')
          await campus('post', 'batches', { ...body, slotStarts: slots.map(time => time + ':00') })
          this.batchId = ''
        }
        if (this.dialog === 'placement') await campus('put', 'records/' + id + '/draft', body)
        if (this.dialog === 'manual') await campus('post', 'batches/' + this.batchId + '/tasks/' + id + '/draft', body)
        if (this.dialog === 'change') await campus('post', 'changes', { ...body, recordId: id })
        this.dialogVisible = false
        this.$message.success('操作成功')
        await this.refresh()
      })
    },
    review (kind, row, approved) {
      const handle = note => this.run(async () => { await campus('put', kind + '/' + row.id + '/review', { approved, note }); await this.refresh() })
      if (approved) handle('')
      else this.$prompt('请输入处理意见', '处理意见', { inputValidator: value => Boolean(value && value.trim()) || '意见不能为空' }).then(({ value }) => handle(value)).catch(() => {})
    },
    removeTerm (row) { this.confirm('删除该学期？', () => campus('delete', 'terms/' + row.id)) },
    clearDraft (row) { this.confirm('撤销该任务的全部草案？', () => campus('delete', 'batches/' + this.batchId + '/tasks/' + row.id + '/draft')) },
    publish () { this.confirm('发布当前草案？发布后的变更须通过调课审批。', () => campus('put', 'batches/' + this.batchId + '/publish')) },
    generate () { this.run(async () => { await campus('post', 'batches/' + this.batchId + '/generate'); await this.loadBatch() }) },
    confirm (message, action) { this.$confirm(message, '请确认').then(() => this.run(async () => { await action(); await this.refresh() })).catch(() => {}) },
    download (path, query) { window.location.assign(campusDownload(path, query)) },
    importTasks (event) {
      const file = event.target.files[0]
      event.target.value = ''
      if (!file || !this.termId) return
      const body = new FormData()
      body.append('file', file)
      this.run(async () => {
        const count = await campus('post', 'terms/' + this.termId + '/tasks/import', body)
        this.$message.success('已导入 ' + count + ' 条任务书')
        await this.loadTasks()
      })
    }
  }
}
</script>

<style scoped>
.campus { max-width: 1450px; margin: 20px auto; padding: 12px; color: #1f3447; }
.workspace-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 22px; }
h1 { font-size: 30px; margin: 0; }
h2 { margin-top: 28px; font-size: 18px; }
.workspace-header p { margin: 4px 0 0; color: #546779; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 12px 0; }
.toolbar .el-button { margin-left: 0; }
.toolbar .el-select, .toolbar .el-date-editor { width: 170px; }
.sign-in { max-width: 420px; }
</style>
