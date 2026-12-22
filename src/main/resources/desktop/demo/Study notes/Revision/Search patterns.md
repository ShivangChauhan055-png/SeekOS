# Finding an element

## Sorted sequences
Use binary search on a sorted sequence.

Set the left and right boundaries. Compare the midpoint to the target, then move exactly one boundary.

## Unsorted sequences
For a single query, a linear scan can avoid the cost of sorting. For repeated exact lookups, build a hash map.
