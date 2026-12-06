import { Search } from 'lucide-react';

export default function SearchField({ className = '', placeholder, ...props }) {
  return (
    <div className={`relative min-w-0 ${className}`}>
      <Search aria-hidden="true" className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-gray-400" size={18} />
      <input {...props} type="search" className="input-field" style={{ paddingLeft: '2.75rem' }}
        placeholder={placeholder} aria-label={props['aria-label'] || placeholder} />
    </div>
  );
}
