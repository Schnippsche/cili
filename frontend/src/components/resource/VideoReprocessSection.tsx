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
  Divider,
  Typography,
} from '@mui/material';
import MovieIcon from '@mui/icons-material/Movie';
import {useMutation} from '@tanstack/react-query';
import {reprocessVideo} from '../../api/resources';

interface Props {
  resourceId: number;
}

/** Admin-only: Analyse + Transcode/Remux für ein bestehendes Video erneut anstoßen. */
export default function VideoReprocessSection({resourceId}: Readonly<Props>) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const reprocess = useMutation({mutationFn: (id: number) => reprocessVideo(id)});

  return (
      <Box>
        <Divider sx={{my: 2}}/>
        <Typography variant="subtitle2" gutterBottom>Video-Verarbeitung</Typography>
        <Button
            size="small"
            startIcon={reprocess.isPending ? <CircularProgress size={14}/> : <MovieIcon/>}
            disabled={reprocess.isPending || reprocess.isSuccess}
            onClick={() => setConfirmOpen(true)}
        >
          Video neu verarbeiten
        </Button>
        {reprocess.isSuccess && (
            <Alert severity="success" sx={{mt: 1, py: 0}}>
              Verarbeitung gestartet — Fortschritt unter Admin → Jobs.
            </Alert>
        )}
        {reprocess.isError && (
            <Alert severity="error" sx={{mt: 1, py: 0}}>Fehler beim Starten der Verarbeitung.</Alert>
        )}

        <Dialog open={confirmOpen} onClose={() => setConfirmOpen(false)} maxWidth="xs" fullWidth>
          <DialogTitle>Video neu verarbeiten?</DialogTitle>
          <DialogContent>
            Das Video wird erneut analysiert und bei Bedarf nach MP4 umgepackt bzw. umgewandelt.
            Untertitel und Metadaten bleiben erhalten.
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setConfirmOpen(false)}>Abbrechen</Button>
            <Button variant="contained" onClick={() => {
              setConfirmOpen(false);
              reprocess.mutate(resourceId);
            }}>
              Starten
            </Button>
          </DialogActions>
        </Dialog>
      </Box>
  );
}
