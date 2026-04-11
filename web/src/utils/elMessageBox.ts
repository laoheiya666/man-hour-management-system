/** Element Plus MessageBox 用户点「取消」或关闭时 reject 的值，需与接口报错区分 */
export function isElMessageBoxCancel(err: unknown): boolean {
  return err === 'cancel' || err === 'close'
}
