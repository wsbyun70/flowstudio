import type { NodeInfo, ValidationIssue } from '../types';

interface Props {
  nodeId: string | null;
  nodeType: string | null;
  properties: Record<string, unknown>;
  catalog: NodeInfo[];
  issues: ValidationIssue[];
  onChange: (nextProps: Record<string, unknown>) => void;
}

function isBlank(v: unknown): boolean {
  if (v == null) return true;
  if (typeof v === 'string') return v === '' || v === 'null';
  if (Array.isArray(v)) return v.length === 0;
  if (typeof v === 'object') return Object.keys(v as object).length === 0;
  return false;
}

export function PropertyPanel({
  nodeId, nodeType, properties, catalog, issues, onChange,
}: Props) {
  if (!nodeId || !nodeType) {
    return (
      <aside className="prop-panel">
        <div className="prop-panel-title">Properties</div>
        <div className="prop-panel-empty">Select a node on the canvas.</div>
      </aside>
    );
  }

  const meta = catalog.find((n) => n.id === nodeType);
  const schemaProps = meta?.schema.properties || [];

  const updateValue = (name: string, raw: string, type: string) => {
    let value: unknown = raw;
    if (type === 'int') {
      const n = Number(raw);
      value = Number.isFinite(n) ? n : raw;
    } else if (type === 'object') {
      try {
        value = JSON.parse(raw);
      } catch {
        value = raw;
      }
    }
    onChange({ ...properties, [name]: value });
  };

  const display = (val: unknown, type: string): string => {
    if (val == null) return '';
    if (type === 'object') {
      try {
        return JSON.stringify(val);
      } catch {
        return String(val);
      }
    }
    return String(val);
  };

  return (
    <aside className="prop-panel">
      <div className="prop-panel-title">
        Properties
        <span className="prop-panel-subtitle">
          {meta?.displayName ?? nodeType}
        </span>
      </div>
      <div className="prop-panel-meta">
        <div><b>Node ID:</b> {nodeId}</div>
        <div><b>Type:</b> {nodeType}</div>
      </div>
      {issues.length > 0 && (
        <div className="prop-issues">
          {issues.map((i, idx) => (
            <div key={idx} className={`prop-issue ${i.level.toLowerCase()}`}>
              <b>{i.level}</b> {i.message}
            </div>
          ))}
        </div>
      )}
      {schemaProps.length === 0 && (
        <div className="prop-panel-empty">No editable properties.</div>
      )}
      {schemaProps.map((sp) => {
        const value = properties[sp.name];
        const isMissingRequired = !!sp.required && isBlank(value);
        return (
          <div className={`prop-row${isMissingRequired ? ' missing-required' : ''}`} key={sp.name}>
            <label className="prop-label">
              {sp.label}
              {sp.required && <span className="prop-required" title="Required">*</span>}
            </label>
            {sp.type === 'object' ? (
              <textarea
                className="prop-input prop-textarea"
                rows={3}
                value={display(value, sp.type)}
                placeholder={sp.defaultValue}
                onChange={(e) => updateValue(sp.name, e.target.value, sp.type)}
              />
            ) : (
              <input
                className="prop-input"
                type={sp.type === 'int' ? 'number' : 'text'}
                value={display(value, sp.type)}
                placeholder={sp.defaultValue}
                onChange={(e) => updateValue(sp.name, e.target.value, sp.type)}
              />
            )}
            <div className="prop-hint">
              type: {sp.type}{sp.required ? ' · required' : ''}
              {isMissingRequired && <span className="prop-missing"> · empty</span>}
            </div>
          </div>
        );
      })}
    </aside>
  );
}
