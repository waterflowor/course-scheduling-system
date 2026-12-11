import { axios } from '@/util/request'

export function campus (method, path, data, params) {
  return axios({ method, url: 'campus/' + path, data, params, timeout: 75000 }).then(response => response.data)
}

export function campusDownload (path, query = {}) {
  const params = new URLSearchParams()
  Object.keys(query).forEach(key => {
    if (query[key]) params.set(key, query[key])
  })
  return (process.env.VUE_APP_BASE_URL || '/') + 'campus/' + path + '?' + params.toString()
}
