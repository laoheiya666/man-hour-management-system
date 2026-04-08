import { defineStore } from 'pinia'
import http from '@/api/http'

export type TaskStatusUiState = { order: string[]; colors: Record<string, string> }
export type ProjectAssignmentUiState = { colors: Record<string, string> }

export const useDisplaySettingsStore = defineStore('displaySettings', {
  state: () => ({
    taskStatusUi: null as TaskStatusUiState | null,
    projectAssignmentUi: null as ProjectAssignmentUiState | null,
    loaded: false,
  }),
  actions: {
    async ensureLoaded() {
      if (this.loaded) return
      await this.reload()
    },
    async reload() {
      try {
        const res = await http.get<{ taskStatusUi: TaskStatusUiState; projectAssignmentUi: ProjectAssignmentUiState }>(
          '/api/display-settings'
        )
        const d = res.data as { taskStatusUi: TaskStatusUiState; projectAssignmentUi: ProjectAssignmentUiState }
        this.taskStatusUi = d.taskStatusUi ?? null
        this.projectAssignmentUi = d.projectAssignmentUi ?? null
      } catch {
        this.taskStatusUi = null
        this.projectAssignmentUi = null
      } finally {
        this.loaded = true
      }
    },
  },
})
