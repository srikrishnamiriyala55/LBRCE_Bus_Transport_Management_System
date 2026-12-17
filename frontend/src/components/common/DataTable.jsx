import React, { useMemo, useState, useRef, useEffect } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { Search, X } from 'lucide-react';
import EmptyState from './EmptyState';
import LoadingSpinner from './LoadingSpinner';

const DataTable = ({ columns, data, loading, emptyMessage = 'No data found', searchable = false, searchPlaceholder = 'Search these records...',
  loadMore, loadingMore = false, scrollKey }) => {
  const [search, setSearch] = useState('');
  const filteredData = useMemo(() => {
    const term = search.trim().toLocaleLowerCase();
    if (!term) return data || [];
    return (data || []).filter((row) => Object.values(row || {}).some((value) => {
      if (value === null || value === undefined || typeof value === 'object') return false;
      return String(value).toLocaleLowerCase().includes(term);
    }));
  }, [data, search]);
  const scrollRef = useRef(null);
  const virtual = filteredData.length > 150;
  const virtualizer = useVirtualizer({
    count: filteredData.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: () => 72,
    overscan: 12,
    enabled: virtual && !loading,
    getItemKey: index => filteredData[index]?.allocationId ?? filteredData[index]?.id ?? filteredData[index]?.studentDbId ?? index,
  });
  useEffect(() => {
    if (scrollRef.current) scrollRef.current.scrollTop = 0;
    virtualizer.measure();
  }, [scrollKey, search]);
  const visible = virtual ? virtualizer.getVirtualItems() : filteredData.map((_, index) => ({ index, key: index }));
  const top = virtual && visible.length ? visible[0].start : 0;
  const bottom = virtual && visible.length ? Math.max(0, virtualizer.getTotalSize() - visible[visible.length - 1].end) : 0;

  if (loading) {
    return <LoadingSpinner message="Loading data..." />;
  }

  if (!data || data.length === 0) {
    return <EmptyState title="No Data" message={emptyMessage} />;
  }

  return (
    <div className="space-y-3">
      {searchable && <div className="relative max-w-lg">
        <Search aria-hidden="true" className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-gray-400" size={18} />
        <input
          type="text"
          inputMode="search"
          className="input-field"
          style={{ paddingLeft: '2.75rem', paddingRight: '2.5rem' }}
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder={searchPlaceholder}
          aria-label={searchPlaceholder}
        />
        {search && <button type="button" aria-label="Clear search" onClick={() => setSearch('')} className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-400 hover:text-gray-700"><X size={17} /></button>}
      </div>}
      {loadMore && <button type="button" className="btn-secondary" onClick={loadMore} disabled={loadingMore}>
        {loadingMore ? 'Loading…' : 'Load more records'}
      </button>}
      {filteredData.length === 0 ? <EmptyState title="No Matching Records" message="No records match the entered search." /> : <div ref={scrollRef} style={virtual ? { maxHeight: '70vh', overflowAnchor: 'none' } : undefined} className="w-full overflow-auto overscroll-x-contain rounded-lg border border-gray-200" role="region" aria-label={`Scrollable data table, ${filteredData.length} matching records`} tabIndex="0">
      <table aria-rowcount={filteredData.length + 1} className="min-w-max w-full divide-y divide-gray-200 bg-white">
        <thead className="sticky top-0 z-10 bg-gray-50">
          <tr>
            {columns.map((col, index) => (
              <th
                key={index}
                className="px-3 sm:px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider"
              >
                {col.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-200">
          {top > 0 && <tr aria-hidden="true"><td colSpan={columns.length} style={{ height: top, padding: 0, border: 0 }} /></tr>}
          {visible.map(item => {
            const rowIndex = item.index;
            const row = filteredData[rowIndex];
            return <tr key={item.key} data-index={rowIndex} ref={virtual ? virtualizer.measureElement : undefined} aria-rowindex={rowIndex + 2} className={rowIndex % 2 === 0 ? 'bg-white hover:bg-gray-100' : 'bg-gray-50 hover:bg-gray-100'}>
              {columns.map((col, colIndex) => (
                <td key={colIndex} className="px-3 sm:px-6 py-3 sm:py-4 whitespace-nowrap text-sm text-gray-700">
                  {col.render ? col.render(row, rowIndex) : row[col.key]}
                </td>
              ))}
            </tr>;
          })}
          {bottom > 0 && <tr aria-hidden="true"><td colSpan={columns.length} style={{ height: bottom, padding: 0, border: 0 }} /></tr>}
        </tbody>
      </table>
      </div>}
    </div>
  );
};

export default DataTable;
