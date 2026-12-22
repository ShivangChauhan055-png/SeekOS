# SeekOS · Implemented design

The supplied design kit defines a 1440 × 900 logical content area shown at 2×. The links below show the live JavaFX content area captured at 1× on Linux. The source of every row is the indexed demo library.

[Dark source preview](images/SeekOS_Phase5_Dark.png) · [Light PDF preview](images/SeekOS_Phase5_Light.png)

## Layout

At 1440 px the sidebar is 248 px, the split is near x = 701 and the search header plus tabs occupy 135 px. The footer is about 38 px. The sidebar tracks 17.2% of the window within 205–266 px. The initial resizable split uses 38% of the remaining space for results. The header has 25 px insets. Rows have a 108 px pitch, reduced to 94 on shorter displays. Below 1030 px navigation moves into a dialog. Below 800 px selecting an item opens a reader with a back action. The OS owns window chrome.

## Color and type

The shared stylesheet is `src/main/resources/desktop/seekos.css`. `.workspace.light` overrides looked-up colors. Buttons, overlays, hover, focus, disabled, active tab, matches and scrollbars share those values.

| Surface | Dark | Light |
| --- | --- | --- |
| Results / sidebar | #101215 / #15171B | #FFFFFF / #F5F7F9 |
| Reader / field | #111316 / #1B1E23 | #FCFDFD / #FFFFFF |
| Divider | #282B32 | #E4E7EB |
| Text / secondary / muted | #F2F4F7 / #C2C6CF / #999FAE | #151D26 / #424D5B / #586679 |
| Accent | #63E2C1 | #00765D |
| Action / foreground | #5DE1BB / #092F26 | #08795F / #FFFFFF |
| Selected / border | #1A332E / #367766 | #E0F6EE / #71BCA6 |
| Code match / text | #553F20 / #FFDC92 | #FFE39A / #5C3900 |

Inter Regular and Bold supply navigation, headings and metadata. DM Mono supplies source code. Local font files retain their SIL licenses. The wordmark is 22 px, search text 17.5 px and standard body text 14.5 px. SVG paths use scalable JavaFX shapes. The supplied folded mark retains its translucent center. The Stage icon uses a PNG exported from the supplied SVG. Java, PDF, Markdown and TXT use orange, red, blue and purple badges with distinct glyphs. Short fades accompany reader and dialog transitions.

## Visual check

Run with a fresh profile, choose Try demo and wait for the three roots. Search `binary search`. Compare BinarySearch.java line 3 in dark mode and Algorithms.pdf page 2 in light mode. At 1440 × 900 compare the first input edge, divider, selected card, tab underline, code gutter and PDF paper. Drag the divider and check resizing. Also check 1280 × 800, 1366 × 768, 1920 × 1080, narrow mode and native scaling on the target machine.

The design reference uses simulated results and macOS shortcuts. Real root order places LowerBound.java before Algorithms.pdf. Saved counts and recent queries reflect usage. Linux displays Ctrl. The viewer adds discreet zoom controls. Font rasterization, scrollbars, window decoration and document content can vary. The desktop uses JavaFX controls, real source and PDFBox rendering. The HTML study and mock images are excluded from the release.
