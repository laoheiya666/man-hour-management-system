/**
 * Strip HTML tags for safe plain-text previews in tables/lists.
 */
export function stripHtml(html: string | null | undefined): string {
  if (html == null || html === '') return ''
  if (typeof document === 'undefined') {
    return html.replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim()
  }
  const div = document.createElement('div')
  div.innerHTML = html
  return (div.textContent || div.innerText || '').replace(/\s+/g, ' ').trim()
}
