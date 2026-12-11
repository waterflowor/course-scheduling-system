<template>
  <el-container>
    <el-aside v-if="scheduler" width="128px">
      <el-menu
        router
        @select="handleSelect">
        <el-menu-item v-for="item in navData"
                      :key="item.code"
                      :index="item.code" :route="item.path">{{item.name}}</el-menu-item>
      </el-menu>
    </el-aside>
    <el-main style="padding: 10px 20px;">
      <router-view/>
    </el-main>
  </el-container>
</template>

<script>
import { campus } from '@/api/campus'

export default {
  name: 'Main',
  components: {
  },
  data () {
    return {
      scheduler: false,
      navData: [
        { code: '00', path: '/campus', name: '教务工作台' },
        {
          code: '01',
          path: '/course-scheduling',
          name: '排课日历'
        },
        {
          code: '02',
          path: '/course-scheduling-list',
          name: '排课列表'
        },
        {
          code: '03',
          path: '/classroom',
          name: '教室'
        },
        {
          code: '04',
          path: '/course',
          name: '课程'
        },
        {
          code: '05',
          path: '/teacher',
          name: '老师'
        },
        {
          code: '06',
          path: '/report',
          name: '报表'
        },
        {
          code: '07',
          path: '/classes',
          name: '班级'
        }
      ],
      currentNavName: ''
    }
  },
  methods: {
    loadUser () {
      campus('get', 'session/me').then(user => {
        this.scheduler = user.role === 'SCHEDULER'
      }).catch(() => { this.scheduler = false })
    },
    handleSelect (key, keyPath) {
    }
  },
  created () {
    this.loadUser()
    this.$root.$on('campus-session', this.loadUser)
  },
  beforeDestroy () {
    this.$root.$off('campus-session', this.loadUser)
  }
}
</script>

<style scoped>

</style>
