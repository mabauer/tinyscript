import { StreamLanguage } from '@codemirror/language'
import { tags } from '@lezer/highlight'

// A template string (`text ${value} text`) may span lines and contain other templates: the
// texts and ${…} values that are open, innermost last
type Frame = { kind: 'text' } | { kind: 'value'; depth: number }

interface State {
  inBlockComment: boolean
  template: Frame[]
}

function copyState(state: State): State {
  return { inBlockComment: state.inBlockComment, template: state.template.map(frame => ({ ...frame })) }
}

// The position after the string literal whose quote is at pos (or the end of the line)
function endOfString(line: string, pos: number): number {
  const quote = line[pos++]
  while (pos < line.length) {
    const c = line[pos++]
    if (c === '\\') { pos++; continue }
    if (c === quote) break
  }
  return Math.min(pos, line.length)
}

/**
 * Scans a template string from pos to its end or to the end of the line, with the open frames
 * (pushed and popped as texts and values open and close). The whole template, with its values,
 * is one string token. Returns the position after the part scanned.
 */
export function scanTemplate(line: string, pos: number, frames: Frame[]): number {
  while (pos < line.length && frames.length > 0) {
    const frame = frames[frames.length - 1]
    const c = line[pos]
    if (frame.kind === 'text') {
      if (c === '\\') { pos += 2; continue }
      if (c === '`') { frames.pop(); pos++; continue }
      if (c === '$' && line[pos + 1] === '{') { frames.push({ kind: 'value', depth: 0 }); pos += 2; continue }
      pos++
    } else {
      if (c === '"' || c === "'") { pos = endOfString(line, pos); continue }
      if (c === '`') { frames.push({ kind: 'text' }); pos++; continue }
      if (c === '{') { frame.depth++; pos++; continue }
      if (c === '}') {
        if (frame.depth === 0) frames.pop()
        else frame.depth--
        pos++
        continue
      }
      pos++
    }
  }
  return Math.min(pos, line.length)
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
  const state: State = { inBlockComment: false, template: [] }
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
    if (state.template.length > 0) {
      pos = scanTemplate(line, pos, state.template)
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
      pos = endOfString(line, start)
      return { text: line.slice(start, pos), type: 'string' }
    }

    // Template strings
    if (ch === '`') {
      state.template = [{ kind: 'text' }]
      pos = scanTemplate(line, pos, state.template)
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
  startState: () => ({ inBlockComment: false, template: [] }),
  copyState,

  token(stream, state): string | null {
    // Inside a template string from the line before
    if (state.template.length > 0) {
      stream.pos = scanTemplate(stream.string, stream.pos, state.template)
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
      stream.pos = endOfString(stream.string, stream.pos - 1)
      return 'string'
    }

    // Template strings
    if (ch === '`') {
      state.template = [{ kind: 'text' }]
      stream.pos = scanTemplate(stream.string, stream.pos, state.template)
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
