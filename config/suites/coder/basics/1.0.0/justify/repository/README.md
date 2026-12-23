# Justify

`lines(text, width)` sets a text in lines of `width` columns.

- Paragraphs are separated by one or more lines that are empty or hold only white space. Words are separated by
  white space, line breaks included. Paragraphs come out separated by exactly one empty string; there is none at the
  start or the end.
- A column is a Unicode code point.
- Lines are filled greedily: each takes as many words as fit with one space between them.
- Every line but the last of its paragraph has exactly `width` columns: the extra spaces are spread over the gaps,
  and when they do not divide evenly the gaps get the remainder one each, starting from the left on the first,
  third, ... such line of the paragraph and from the right on the second, fourth, ... Lines that need no remainder
  count too.
- The last line of a paragraph, and a line with a single word, are left aligned with one space between words and no
  trailing space.
- A word longer than `width` is cut into pieces of `width - 1` code points followed by `-`, until what is left fits
  in `width`. Each piece with its `-` is a line of its own; what is left is an ordinary word that further words may
  join.
- `width` below 2 throws `IllegalArgumentException`.
