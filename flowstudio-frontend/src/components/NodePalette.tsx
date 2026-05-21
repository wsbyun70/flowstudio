import type { NodeInfo } from '../types';

interface Props {
  nodes: NodeInfo[];
}

export function NodePalette({ nodes }: Props) {
  const onDragStart = (e: React.DragEvent, node: NodeInfo) => {
    e.dataTransfer.setData('application/flowstudio-node-type', node.id);
    e.dataTransfer.setData('application/flowstudio-node-display', node.displayName);
    e.dataTransfer.effectAllowed = 'move';
  };

  const byCategory = nodes.reduce<Record<string, NodeInfo[]>>((acc, n) => {
    const cat = n.schema.category || 'Other';
    (acc[cat] ||= []).push(n);
    return acc;
  }, {});

  return (
    <aside className="palette">
      <div className="palette-title">Nodes</div>
      {Object.entries(byCategory).map(([category, list]) => (
        <div key={category} className="palette-group">
          <div className="palette-group-title">{category}</div>
          {list.map((n) => (
            <div
              key={n.id}
              className="palette-item"
              draggable
              onDragStart={(e) => onDragStart(e, n)}
              title={n.id}
            >
              {n.displayName}
            </div>
          ))}
        </div>
      ))}
    </aside>
  );
}
