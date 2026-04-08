let onUnauthorized: () => void = () => {}

export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn
}

export function triggerUnauthorized() {
  onUnauthorized()
}
