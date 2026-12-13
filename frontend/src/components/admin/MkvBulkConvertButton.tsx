import {useState} from 'react';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
} from '@mui/material';
import MovieIcon from '@mui/icons-material/Movie';
import {useMutation} from '@tanstack/react-query';
import {reprocessAllMkv} from '../../api/resources';

/** Admin: alle MKV-Videos auf einmal nach MP4 umpacken bzw. umwandeln lassen. */
export default function MkvBulkConvertButton() {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const convert = useMutation({mutationFn: reprocessAllMkv});

  return (
      <Box sx={{mb: 2}}>
        <Button
            variant="outlined"
            size="small"
            startIcon={convert.isPending ? <CircularProgress size={14}/> : <MovieIcon/>}
            disabled={convert.isPending}
            onClick={() => setConfirmOpen(true)}
        >
          Alle MKV-Videos nach MP4 umwandeln
        </Button>
        {convert.isSuccess && (
            <Alert severity="success" sx={{mt: 1, py: 0}}>
              {convert.data.queued === 0 && convert.data.skipped === 0
                  ? 'Keine MKV-Videos gefunden.'
                  : `${convert.data.queued} Video(s) eingereiht`
                    + (convert.data.skipped > 0 ? `, ${convert.data.skipped} übersprungen (Verarbeitung läuft bereits)` : '')
                    + ' — Fortschritt in der Tabelle unten.'}
            </Alert>
        )}
        {convert.isError && (
            <Alert severity="error" sx={{mt: 1, py: 0}}>Fehler beim Starten der Umwandlung.</Alert>
        )}

        <Dialog open={confirmOpen} onClose={() => setConfirmOpen(false)} maxWidth="xs" fullWidth>
          <DialogTitle>Alle MKV-Videos umwandeln?</DialogTitle>
          <DialogContent>
            Alle Videos mit der Endung .mkv werden analysiert und nach MP4 umgepackt bzw. umgewandelt.
            Das läuft im Hintergrund und kann je nach Anzahl dauern. Untertitel und Metadaten bleiben erhalten.
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setConfirmOpen(false)}>Abbrechen</Button>
            <Button variant="contained" onClick={() => {
              setConfirmOpen(false);
              convert.mutate();
            }}>
              Starten
            </Button>
          </DialogActions>
        </Dialog>
      </Box>
  );
}
