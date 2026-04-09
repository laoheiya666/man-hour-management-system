/** 管理端分页表格「序列」列：当前页在全局列表中的连续序号（从 1 开始） */
export function adminListRowSeq(pageCurrent: number, pageSize: number, indexInPage: number): number {
  return (pageCurrent - 1) * pageSize + indexInPage + 1
}
