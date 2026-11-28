import { StreamLanguage } from '@codemirror/language'
import { tags } from '@lezer/highlight'

interface State {
  inBlockComment: boolean
  // Inside a template string (`…`), which may span lines; its ${…} hold names and paths
  inTemplate: boolean
}

/**
 * The position after the template string text from pos: after its closing ` (then inTemplate is
 * false), or the end of the line (then it goes on in the next line).
 */
export function scanTemplate(line: string, pos: number, state: State): number {
  while (pos < line.length) {
    const c = line[pos++]
    if (c === '\\') { pos++; continue }
    if (c === '`') { state.inTemplate = false; return pos }
  }
  state.inTemplate = true
  return line.length
}

// Keywords and literals of the tinyscript grammar (Tinyscript.xtext)
const KEYWORDS = new Set([
  'let', 'const', 'function', 'class', 'interface', 'implements', 'if', 'else', 'for', 'while', 'break', 'continue', 'throw', 'try', 'catch', 'return',
  'new', 'this', 'typeof', 'instanceof', 'delete', 'import', 'export', 'from', 'as',
])

const ATOMS = new Set([
  'assert', 'true', 'false', 'null', 'undefined',
])

/**
 * Tokenize a single line of code into an array of {text, type} tokens.
 * Used by tests; the StreamLanguage definition uses the same logic.
 */
export function tokenizeLine(line: string): Array<{ text: string; type: string | null }> {
  return tokenizeLines([line])[0]
}

/**
 * Tokenize lines, with the state (block comments, template strings) carried from line to line.
 */
export function tokenizeLines(lines: string[]): Array<Array<{ text: string; type: string | null }>> {
  const state: State = { inBlockComment: false, inTemplate: false }
  return lines.map(line => tokenizeOneLine(line, state))
}

function tokenizeOneLine(line: string, state: State): Array<{ text: string; type: string | null }> {
  const result: Array<{ text: string; type: string | null }> = []

  // Minimal stream impl that covers what our token() function needs
  let pos = 0

  function makeToken(): { text: string; type: string | null } | null {
    if (pos >= line.length) return null
    const start = pos

    // Inside block comment
    if (state.inBlockComment) {
      while (pos < line.length) {
        if (line[pos] === '*' && line[pos + 1] === '/') {
          pos += 2
          state.inBlockComment = false
          break
        }
        pos++
      }
      return { text: line.slice(start, pos), type: 'comment' }
    }

    // Inside a template string from the line before
    if (state.inTemplate) {
      pos = scanTemplate(line, pos, state)
      return { text: line.slice(start, pos), type: 'string' }
    }

    // Skip whitespace
    if (/\s/.test(line[pos])) {
      while (pos < line.length && /\s/.test(line[pos])) pos++
      return { text: line.slice(start, pos), type: null }
    }

    const ch = line[pos++]

    // Strings
    if (ch === '"' || ch === "'") {
      while (pos < line.length) {
        const c = line[pos++]
        if (c === '\\') { pos++; continue }
        if (c === ch) break
      }
      return { text: line.slice(start, pos), type: 'string' }
    }

    // Template strings
    if (ch === '`') {
      pos = scanTemplate(line, pos, state)
      return { text: line.slice(start, pos), type: 'string' }
    }

    // Comments
    if (ch === '/') {
      if (line[pos] === '/') {
        pos = line.length
        return { text: line.slice(start, pos), type: 'comment' }
      }
      if (line[pos] === '*') {
        pos++
        state.inBlockComment = true
        while (pos < line.length) {
          if (line[pos] === '*' && line[pos + 1] === '/') {
            pos += 2
            state.inBlockComment = false
            break
          }
          pos++
        }
        return { text: line.slice(start, pos), type: 'comment' }
      }
      // Eat compound operators like /=
      if (line[pos] === '=') pos++
      return { text: line.slice(start, pos), type: 'operator' }
    }

    // Numbers
    if (/\d/.test(ch)) {
      while (pos < line.length && /[\w.]/.test(line[pos])) pos++
      return { text: line.slice(start, pos), type: 'number' }
    }

    // Identifiers and keywords
    if (/[a-zA-Z_$]/.test(ch)) {
      while (pos < line.length && /[\w$]/.test(line[pos])) pos++
      const word = line.slice(start, pos)
      if (KEYWORDS.has(word)) return { text: word, type: 'keyword' }
      if (ATOMS.has(word)) return { text: word, type: 'atom' }
      return { text: word, type: 'variableName' }
    }

    // Multi-char operators
    if (/[+\-*%=<>!&|^~?]/.test(ch)) {
      while (pos < line.length && /[+\-*%=<>!&|^~?]/.test(line[pos])) pos++
      return { text: line.slice(start, pos), type: 'operator' }
    }

    // Single-char punctuation (parens, brackets, comma, colon, semicolon, dot, …)
    return { text: ch, type: null }
  }

  while (pos < line.length) {
    const tok = makeToken()
    if (tok) result.push(tok)
  }
  return result
}

export const tinyscriptLanguage = StreamLanguage.define<State>({
  startState: () => ({ inBlockComment: false, inTemplate: false }),

  token(stream, state): string | null {
    // Inside a template string from the line before
    if (state.inTemplate) {
      stream.pos = scanTemplate(stream.string, stream.pos, state)
      return 'string'
    }

    // Inside block comment
    if (state.inBlockComment) {
      while (!stream.eol()) {
        if (stream.match('*/')) {
          state.inBlockComment = false
          break
        }
        stream.next()
      }
      return 'comment'
    }

    if (stream.eatSpace()) return null

    const ch = stream.next()
    if (ch === null) return null

    // Strings
    if (ch === '"' || ch === "'") {
      while (!stream.eol()) {
        const c = stream.next()
        if (c === '\\') { stream.next(); continue }
        if (c === ch) break
      }
      return 'string'
    }

    // Template strings
    if (ch === '`') {
      stream.pos = scanTemplate(stream.string, stream.pos, state)
      return 'string'
    }

    // Comments
    if (ch === '/') {
      if (stream.eat('/')) {
        stream.skipToEnd()
        return 'comment'
      }
      if (stream.eat('*')) {
        state.inBlockComment = true
        while (!stream.eol()) {
          if (stream.match('*/')) {
            state.inBlockComment = false
            break
          }
          stream.next()
        }
        return 'comment'
      }
      stream.eat('=')
      return 'operator'
    }

    // Numbers
    if (/\d/.test(ch)) {
      stream.eatWhile(/[\w.]/)
      return 'number'
    }

    // Identifiers and keywords
    if (/[a-zA-Z_$]/.test(ch)) {
      stream.eatWhile(/[\w$]/)
      const word = stream.current()
      if (KEYWORDS.has(word)) return 'keyword'
      if (ATOMS.has(word)) return 'atom'
      return 'variableName'
    }

    // Operators
    if (/[+\-*%=<>!&|^~?]/.test(ch)) {
      stream.eatWhile(/[+\-*%=<>!&|^~?]/)
      return 'operator'
    }

    return null
  },

  languageData: {
    commentTokens: { line: '//', block: { open: '/*', close: '*/' } },
  },
})

// Expose tags for consumers that need to configure a highlighter
export { tags }
